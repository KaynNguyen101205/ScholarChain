# 4G-B: frozen design, addendum 1 (orchestrator; answers code-reviewer review 4G-B-REVIEW-1)

**Review 1:** **REQUEST_CHANGES** (2 HIGH, 6 MEDIUM, 4 LOW, 1 INFO).
- It **confirmed** every OBSERVED count and line number in `16` against the sample.
- It confirmed every code reference in `16` against the current code.
- It confirmed both catalog budgets: 42 counters of at most 64; 106 tallies of at most 128, the longest 36 characters.

**Precedence: this addendum, then `16`.** Each item answers the finding with the same number.

## 1. The independent expected-value inputs, now fully bound (HIGH)

`16`'s "this record only" is replaced. **C2's allowed input set** is exactly the list below, recorded by path and full SHA-256 in the C2 gate **before C3 starts**. Nothing else may be read: no `modules/**` and no production code.

**Evidence and design:**
- the three sample files (full hashes in §13);
- `16` and this addendum `17`.

**test-engineer's own independent implementations**, at their current tracked hashes, for the wire forms and normalization:

| File | Supplies |
|---|---|
| `tests/contracts/tools/gen_id_vectors.py` | the IdHash framing `<utf8 byte length>:<utf8 bytes>,`, the tag then `v1` field order, and the work, mention and `scv1` venue IDs (tag `scholarchain.venue`) |
| `tests/contracts/tools/gen_source_assertion_vectors.py` | the `sia1` preimage and field order, and source-identifier-assertion-v1 |
| `tests/contracts/tools/gen_text_normalization_vectors.py` | text-normalization-v1: the whitespace set, collapse, NFC and `Locale.ROOT` lowercasing; `folded`; `lexicalDoi` |
| `tests/adversarial/hadoop/tools/expected_openalex_demo.py` | the J02 output wire forms: work-v1 in the bundle, author-mention-v1, provenance-v1 fields and order, source-reject-v1, the field-tallies line, and the stats lines |
| `tests/adversarial/hadoop/tools/expected_dblp_types.py` | the venue-v1 wire form and the venue stats line, as rendered for J01 `venues` |

**Also allowed:** `modules/hadoop/JOBS.md` **at HEAD `f529c2b`**, read through `git show f529c2b:modules/hadoop/JOBS.md`, for the existing J02 output descriptions **only**. **Catalog names come only from `16` §5.**

**Crossref-specific wire facts** that the inputs above do not give, frozen here:

| Fact | Value |
|---|---|
| The provenance `producer` on every Crossref record | `SourceNormalizeJob`, the same J02 job as OpenAlex |
| `policyVersion` | `crossref-slice-v1` |
| `sources` | `[SourceRef(CROSSREF, "crossref-doi-cohort-2026-11-04", <recordId>)]` |
| The venue line in the CROSSREF `venues` output | venue-v1 in the same wire form as J01 venues, with `sources = []` and `sourcesPointer = "works-by-venueId:" + venueId` |
| The venue stats line | `{"kind":"venue","key":"V|<venueId>","values":n,"distinct":d}`, the J01 form |
| Work stats lines | the existing J02 form |

**If any wire fact is still undetermined from this set,** C2 records it as an `interpretations[]` entry and an OPEN QUESTION, and the orchestrator rules **before C3**. C2 must not guess silently.

## 2. The negative self-test, made sound (HIGH)

Each case is built on a **copy** of real C0 baseline run trees.

**Which tree is edited:**
- **n1 (the hazard case): edit the BASELINE copy,** `dblp-slice-v2` to `dblp-slice-v1` at `DblpExtractJob/works provenance.policyVersion`. The 4F tool normalizes v1 to v2 only in the baseline-to-after direction, so only this shows the hazard.
- n2-n5 edit the after copy.

**Re-sealing:** in the edited tree, the **whole hash chain is re-sealed** by the self-test before comparison:
- job-completion `files[]`/`inputs[]` hashes and byte counts;
- `.crc` sidecars;
- run-completion `completionSha256`;
- downstream manifest, completion and outcome upstream bindings, `upstreams[].files[]` included.

This uses the same rehash method as `phase-4f/tools/selftest-compare-v2.py`.

**Pass rule for every case:**
- the comparator reports **0 rule-A (hash-binding or `.crc`) problems**;
- **at least 1 problem located at the edited label site**;
- for n1-n6, exit 1;
- for the positive control, exit 0.

**The n1 control:** the 4F tool on the n1 pair must exit 0 with 0 problems. That proves the hazard exists and that the strict tool closes it.

## 3. No silent skip

The strict tool `compare-strict.py` **byte-compares every file it does not classify,** instead of the 4F `else: continue` (`compare-regression-runs-v2.py:701-702`). Any such file that differs is a problem.

**Added negative case n6:** a label change in a run-tree file the 4F tool skips (the self-test picks one such file present in a baseline tree), re-sealed where it is bound. The strict tool must exit 1.

## 4. Snapshot and batch, enforced

**`checkParameters`** (`SourcePipeline.scala:205-207`): for `source = CROSSREF`, `CrossrefSnapshot.problem(snapshot)` must be None. Otherwise the run is **REFUSED before any write**, with the detail "the CROSSREF snapshot must be a crossref-doi-cohort-YYYY-MM-DD label, not a batch ID". This uses the existing `refuse(...)` path, the same mechanism as the existing snapshot-label refusal, and adds no new refusal code.

**New refusal test T-R8:**
- `--source CROSSREF --snapshot crossref-doi-cohort-2026-11-04-b1` is REFUSED with no run directory;
- a malformed label is refused;
- the valid label is accepted.

This joins `16` §6. `SourcePipeline.scala:205-207` joins `16` §8.

## 5. Edit scope widened, still closed

These replace or extend the `16` §8 rows:

| File | Allowed places |
|---|---|
| `SourcePipeline.scala` | :205-207 (§4); :386; :400; **:406-432**, the per-source catalogs, invariants and the DOI-outcome check at :422-423 made per-source (OpenAlex unchanged, Crossref per `16` §5); :631 |
| `PublicationGate.scala` | :649 (scaladoc) and :665-666 |
| `SourceRejectRecord.scala` | :89-92, scaladoc only: `key` = the raw `id` (OpenAlex) or the raw `DOI` (Crossref) |
| `modules/hadoop/JOBS.md` | :360 (heading), :362, :490, :602, plus the new Crossref subsection |
| `modules/core/src/test/resources/domain/README.md` (domain-engineer) | an appended "Phase 4G Crossref contract (added; the files above are unchanged)" section |

Any other line needed is BLOCKED-ON, with the line named.

## 6. core212 coverage, stated honestly

- The domain file `crossref-contract-vectors.synthetic.json` holds **synthetic inputs only**, the DEFENSIVE cases and synthetic analogues, so the directory's README stays true.
- **Exact OBSERVED-value checks** (the 28 real DOIs and the 47 real names) happen in **contractTests, against `core` only**, using test-engineer's independent vectors.
- **core212 coverage of real data is property-level:** a new domain spec `CrossrefObservedSampleSpec` in shared `src/test/scala` reads the repository file `datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.part-01.jsonl` and **checks its SHA-256 first**. Then, in both `core/test` and `core212/test`, it asserts that:
  - `recordId(raw) == raw` for all 28;
  - the basis counts are 41 GIVEN_FAMILY and 6 FAMILY_ONLY;
  - each mention ID equals `mnt1` recomputed in-test from the documented preimage;
  - `crossrefWorkId` is Right for all 28.

  This is stated as the core212 limit.

## 7. The reject excerpt (F-8 revised)

**For every Crossref reject, `excerpt = ""`**, whatever the line holds, and every Crossref reject counts the tally `REJECT_EXCERPT_SUPPRESSED`.
- This closes the escaped-key bypass (for example `"abstract"`) by construction.
- `byteLength`, `sha256`, `offset`, `reason`, `fieldPath` and `key` still identify the line.
- OpenAlex excerpts are unchanged.
- **Owner check in C3:** if `source-reject-v1` validation refuses an empty excerpt for a non-empty line, hadoop-engineer reports BLOCKED-ON. No schema change is authorized.

## 8. Ambiguous tally triggers, made exact

| Tally | Exact rule | OBSERVED value |
|---|---|---|
| `NOT_STORED_FIELD` | **+1 per present key per record**, for each of `published-print`, `published-online`, `created`, `deposited`, `indexed`, `member`, `prefix`, `publisher`, `is-referenced-by-count` | 26 + 6 + 28 × 7 = **228** |
| `ISSN_NOT_STORED` / `ISBN_NOT_STORED` | +1 per array **value** | 16 / 38 |
| `ROLE_NOT_STORED`, `SEQUENCE_NOT_STORED` | +1 per author whose key is present | 47 / 47 |
| `NAME_PARTS_NOT_STORED` | +1 per author whose name has basis GIVEN_FAMILY | 41 |
| `FIELD_MISSING_<KEY>` | +1 per record, or per author for author sub-keys, where the key is absent. **It applies to `author` too** | `FIELD_MISSING_AUTHOR` 12, `FIELD_MISSING_CONTAINER_TITLE` 6, `FIELD_MISSING_PUBLISHED_PRINT` 2, `FIELD_MISSING_PUBLISHED_ONLINE` 22, `FIELD_MISSING_ISSN` 19, `FIELD_MISSING_ISBN` 8, `FIELD_MISSING_GIVEN` 6 |
| `ZERO_AUTHOR_WORK` | **in addition to** `FIELD_MISSING_AUTHOR`, +1 per record with no mention, whether the key is absent, null or `[]` | 12 |

**Counting unit and scope:**
- Tallies count over **every visited line,** rejected lines included, as in the OpenAlex rule.
- Counters (`16` §5) count accepted lines unless their name says otherwise.

**C2 derives every value independently.** The OBSERVED values in this table are consult predictions, for cross-checking only.

## 9. The departure from `next-slice-4g/08` D-C3, recorded

`08` D-C3 said "ISSN as an externalId only if observed". ISSN **was** observed (9 records). F-2 nevertheless makes ISSN a counted loss, because the data never states which `container-title` member an ISSN belongs to, and storing it would assert that association.

**This is an explicit departure from `08`, within order `13`** ("Define ISSN/ISBN preservation or counted loss"). H-G1 remains the override.

## 10. DEFENSIVE outcomes, defined

All of these are tested on synthetic lines only.

**`issued`:**
- missing `date-parts`, `date-parts: []`, `[[]]`: reject `MALFORMED_FIELD`;
- `[[null]]`: year None with `ISSUED_YEAR_NULL`;
- `[[y, null]]` with y valid: year y and `ISSUED_DATE_PRECISION_DROPPED`;
- `[[y]]` with y an integer outside 1000-9999: reject `INVALID_YEAR`;
- y a string or float: reject `MALFORMED_FIELD`.

**`published-print` / `published-online`:** `[[null]]` or any unreadable shape gives `NOT_STORED_FIELD_UNREADABLE`. The field is still counted `NOT_STORED_FIELD`, and there is no conflict check. **There is never a reject and never a year source.**

**DOI:**
- absent: reject `MISSING_ID`;
- null or not a string: reject `MALFORMED_FIELD`;
- control characters or a lone surrogate: `INVALID_TEXT`;
- other helper Lefts: `INVALID_ANCHOR`.

**title:** null, not an array, or a member that is neither string nor null gives `MALFORMED_FIELD`. A null member gives `NULL_MEMBER_TITLE`. No non-blank member gives `MISSING_TITLE`.

**`deposited` shape:** an object with a string `date-time` matching `^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z$`. Anything else gives `NOT_STORED_FIELD_UNREADABLE`.

**Expected JSON types of the read-only fields:**

| Field | Type |
|---|---|
| `created`, `indexed` | object |
| `member`, `prefix`, `publisher` | string |
| `is-referenced-by-count` | integer |
| `ISSN`, `ISBN` | array of string |

A wrong type gives `NOT_STORED_FIELD_UNREADABLE`, except that a wrong-typed `ISSN` or `ISBN` member gives `MALFORMED_FIELD`.

**Affiliation `id` entry:**
- no `id-type`, or a non-string `id-type`: `AFFILIATION_ID_OTHER_TYPE`;
- `id-type` `ROR` with a non-string `id`: `MALFORMED_FIELD`.

**ORCID** with control characters or a lone surrogate: reject `INVALID_TEXT`.

## 11. Labels corrected

| Item | Label |
|---|---|
| container-title null and blank | DEFENSIVE |
| ISSN null and blank members | DEFENSIVE |
| affiliation null and blank | DEFENSIVE |
| `FIELD_MISSING_PUBLISHED_PRINT` | OBSERVED 2 (L21, L27) |
| `FIELD_MISSING_ISBN` | OBSERVED 8 |

**Bounds table correction:** "Authors per work, OBSERVED 22" stays. For the `TOO_MANY_ARRAY_MEMBERS` arrays (`title`, `container-title`, `ISSN`, `ISBN`, `issued.date-parts`, `affiliation`, `role`, `affiliation[k].id`), the OBSERVED maximum is **2**, against the bound of 1,024.

## 12. OpenAlex byte identity, worded correctly

**Replaces `16` §9's sentence.** openalex-r1/r2 output parts, completions, catalogs and tallies must be **byte-identical**. `run-manifest.json` and `run-outcome.json` must be equal **apart from the environment-masked keys** (`startedAt`, `endedAt`, peaks and job IDs), with **no label masking**.

## 13. Full sample hashes (the record C2 binds to)

```text
0835aa5058077e2ebfcfbf87b3a10bb7f21973e2f5c84935a4f98d8cfd4b28ea  datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.part-01.jsonl
1af57d810542685235bf1ec0805e5c23cb2193754ceda439fa20d5e2a1f0a132  datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.meta.json
0d931f369655eeb403471f899442bd378cef6761e1928ad48691cf4ae0b4ef2f  datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.provenance.jsonl
```
