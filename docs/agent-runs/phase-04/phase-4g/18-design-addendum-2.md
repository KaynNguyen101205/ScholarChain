# 4G-B: frozen design, addendum 2 (orchestrator; answers code-reviewer review 4G-B-REVIEW-2)

**Review 2:** **REQUEST_CHANGES** (2 MEDIUM, 3 LOW, 2 INFO).
- Findings 2-4 and 7-13 of review 1 are resolved.
- The code claims were verified: the generators' framing and wire forms, `rehash` and `recrc`, `refuse()` writing nothing before the run directory exists, empty excerpts passing validation, the §8 predictions, and the full hashes.

**Precedence: this addendum, then `17`, then `16`.**

## 1. Who supplies which wire form (replaces `17` §1's "Supplies" column; the allowed input set is unchanged)

| File (allowed set, `17` §1) | Supplies |
|---|---|
| `tests/contracts/tools/gen_id_vectors.py` | the IdHash framing (`field`, :31), the tag-then-`v1` order, and the work, mention and `scv1` venue IDs (tag `scholarchain.venue`, :265) |
| `tests/contracts/tools/gen_source_assertion_vectors.py` | the `sia1` preimage (:90-91); the source-identifier-assertion-v1 and provenance-v1 wire text (:347-371) |
| `tests/contracts/tools/gen_text_normalization_vectors.py` | text-normalization-v1: the 25-code-point whitespace set (:40-46), collapse, `folded` (:110-112), `lexicalDoi` (:144) |
| `tests/adversarial/hadoop/tools/expected_dblp_types.py` | the work-v1, author-mention-v1 and provenance-v1 line rendering (:1230-1252); venue-v1 with `sources=[]` and the `works-by-venueId:` pointer, and the venue stats line (:1286-1308) |
| `git show f529c2b:modules/hadoop/JOBS.md` | the field-tallies `{"tally":"<name>","count":<n>}` line (:527); the J02 work stats line `{"kind":"work","key","values","distinct","conflict","authors","assertions","associations"}` (:529-531); the `source-reject-v1` field order (:508-512). Citations corrected after review 3 |
| `tests/adversarial/hadoop/tools/expected_openalex_demo.py` | **only** the 4C pattern of an independent J02 expectation tool. It renders **no** wire line, so no wire form is taken from it |

## 2. `SourcePipeline.scala` scope (replaces the row in `17` §5)

**Allowed places:**
- **:205-221**: the CROSSREF snapshot check (`17` §4), and the source refusal at :208-221, which now accepts {OPENALEX, CROSSREF};
- :386; :400; :406-432; :631.

## 3. The n6 fallback

If no baseline run-tree file falls into the 4F tool's skip branch, the self-test **injects the same new unclassified file into both copies**, a JSON file with a label value, **with the label differing**. The strict tool must exit 1 with a problem at that file, and the 4F tool, as a control, exits 0.

## 4. `SourceRejectRecord.scala` scope

Widened to **:85-92, scaladoc only.** The `excerpt` doc gains: "for CROSSREF, always `\"\"` (`crossref-slice-v1`)". The `key` doc gains: "or the raw `DOI` for CROSSREF".

`JOBS.md:512` is qualified only inside the new Crossref subsection, which is already allowed.

## 5. `CrossrefObservedSampleSpec` added to the closed list

- **domain-engineer, new file:** `modules/core/src/test/scala/scholarchain/domain/CrossrefObservedSampleSpec.scala`, in shared source.
- **How it finds the repository root:** exactly the `DblpTestSupport.scala:230-237` method. It walks up from the spec class's code-source location (`getProtectionDomain.getCodeSource.getLocation`) until a directory containing `build.sbt` is found. This works for `core` and for `core212` under `.variants/core212` (corrected after review 3).
- It checks the part-01 SHA-256 (`17` §13) before asserting anything. If the file or the root is not found, it **fails**; it does not skip.

## 6. The OpenAlex comparison masks (refines `17` §12)

openalex-r1/r2 are compared with **the 4F environment masks**: the time and peak keys, job IDs, the `FileSystemCounter` group, and the `TaskCounter` environment counters (`compare-regression-runs-v2.py:94-96`, :275-276).

**Excluded:** the label-compressed-counter mask, and every label normalization.

## 7. Noted

The core212 mention-ID check recomputes `mnt1` with core's own IdHash. It is **property-level**, as `17` §6 already states. The independent formula check is contractTests against `core`.
