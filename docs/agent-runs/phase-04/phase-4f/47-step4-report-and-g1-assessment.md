# 4F step 4: test-engineer report (summary), and the scoped G1 assessment (orchestrator)

## Step 4 (order `41`)

**Status:** COMPLETE. No production defect was found, and no production file was edited.

**Gates** (`modules/hadoop/target/4f/s4`, copied to `gates/s4/`; the orchestrator re-read them):

| Gate | Result | Bracket |
|---|---|---|
| **s4-focused** (`hadoop/testOnly scholarchain.adversarial.*`) | **exit=0**, 472 succeeded, 0 failed, "All tests passed." | identical=yes, `3dd4fbbb534b281f084de7d34db777db75d723d04333fbc8bb48881be4edc56b`, empty diff |
| **s4-check** (`sbt check`) | **exit=0**, 0 `*** FAILED` lines. markTestRun: contractTests 709, core 1461, core212 1461, **hadoop 1243**, sparkAnalytics 5, and entityResolution, rag, services and storage at 0 each. All Passed | identical=yes, same snapshot, empty diff |

hadoop's 1243 tests are the 1223 of s3-2 plus 20 new ones. s4-check refreshed `.claude/.last-test-run`. The pin differences are the same 3 known lines.

**The 12 step-4 tests now pass.** The agent reports what each asserts before and after; no assertion was weakened, and several are stronger:
- DblpFraming now asserts every tag's RECORD_TYPE count and the exact accepted key set.
- DblpTrackedInputs checks all 69 counters of the T1 fixture entry.
- IdentifierIntegrity uses `dblp-slice-v9` and gains a mixed-label case.

**New specs:**
- **DblpTypeCoverageAdversarialSpec** (8 tests):
  - (a) The tracked raw subset, run as **REAL_RAW_EXTRACT** with its declarations through J01→J07→J08, is compared field by field with the independent `dblp-types-raw.expected.json`: every work field, ID and provenance, the mentions, venues, rejects, teams, stats, authorships and pairs, all 69 counters, and the scalars. **0 differences.** The code-point table holds on JDK 17.
  - (b) The adversarial document gives 0 differences.
  - (c) The refusal document is REFUSED, exit 2, FRAMING_FAILED TOP_LEVEL_TEXT.
- **LabelPrescanAdversarialSpec** (11 tests):
  - the identifier driver: v2 control; consistent v1 recorded as v1; three mixes FAILED UNSUPPORTED_UPSTREAM_POLICY with run-outcome only (one of them a mention-line-only mix, B-4);
  - the candidate driver: control; a consistent v1 chain; UPSTREAM_SET_INCONSISTENT with nothing written;
  - the downstream DBLP evidence set is exactly {REAL_RESERIALIZED, SYNTHETIC};
  - an identifier or candidate run bound to a REAL_RAW_EXTRACT J01 run is REFUSED UPSTREAM_REFUSED, and its SYNTHETIC twin is not.

**identifier-demo.expected.json** was regenerated through its script, following `24` A-11. The outputs are in `gates/s4/a11/`:
1. `--check` on the base;
2. the script edit;
3. `--dblp-policy dblp-slice-v1` is byte-identical to the base (`7e63e790…`);
4. `git diff --numstat` = `6 6`, all `originPolicyVersion`;
5. the field-scoped v1 substitution equals the base;
6. `--check`.

The new SHA-256 is `358ae0ad…71df`.

**OQ-T1-2:** the field diff is in `gates/s4/oq-t1-2/`. The recorded copies were verified against `gates/t1-record`:
- raw: 3,621 leaves, 0 differences;
- fixture: 428 leaves, 0 differences;
- adversarial: exactly 2 differences, UNMAPPED_CHILD_ELEMENT null→18 and its "post-hoc … not independent" note. New SHA-256 `633151bd…457e`.

`expected_dblp_types.py` changed only to emit that one value (new SHA-256 `d4045d6f…c4b2f`). The other T1 files are byte-identical to their recorded hashes.

**Carried risks:**
- A-3's candidate-side mixed label (REFUSED UPSTREAM_REFUSED with an INTEGRITY detail) is tested only by hadoop's CandidateLabelPrescanSpec, not adversarially.
- The detail texts of the REAL_RAW_EXTRACT and framing refusals are not asserted.
- Q11, the multibyte excerpt cut, is not exercised.
- The informational `evidenceClass` field inside the raw T1 file still reads `REAL_DBLP_RAW_VERBATIM_SUBSET`. The spec asserts the run's class REAL_RAW_EXTRACT separately.

## G1 assessment (scoped; human order: "G1 closure is limited to shapes actually exercised by J01; multiline_title and rel remain open")

**Evidence base:** J01 parsed the tracked raw subset of 40 verbatim dump records, with the tracked declarations, in committed tests:
- DblpTypeCoverageAdversarialSpec (a), against test-engineer's independent expected values, with 0 differences;
- hadoop's own DblpTypeRulesSpec and DblpRawExtractEvidenceSpec.

It also ran the k=2000 re-cut, 12,027 verbatim records, with exact count agreement against `18` (`46`). That run is supporting run evidence only, not closure evidence (see Limits).

| Shape (`22` §9, `24` A-12) | Exercised by J01 on raw bytes | 4F status |
|---|---|---|
| Entity references (titles, names) | Yes, mapped. 0 differences | **Closed for this evidence** |
| Title markup `<i>`, `<sub>`, `<sup>`, `<tt>` | Yes, mapped into title text. 0 differences | **Closed for this evidence** |
| Homonym-number names | Yes, mapped (rawName, normalizedName). 0 differences | **Closed for this evidence** |
| Author `orcid` attribute | Yes, mapped (sourceAuthorIds). 0 differences | **Closed for this evidence** |
| Several `ee` | Yes, mapped (sourceUrls, DOI). 0 differences | **Closed for this evidence** |
| `journal` | Yes, mapped (journal venue ID, venueType "journal"). 0 differences | **Closed for this evidence** |
| An authored article with a journal | Yes, mapped. 0 differences | **Closed for this evidence** |
| `editor` | Yes, **counted only** (EDITOR_NAMES, EDITOR_ONLY_WORKS). Editors are never authors | Closed as **counted, not mapped** |
| `crossref` | Yes, **counted only** (CROSSREF_ELEMENTS) | Closed as **counted, not mapped** |
| `ee type` attribute | Yes, **counted only** (UNMAPPED_ATTRIBUTE) | Closed as **counted, not mapped** |
| `cdate` | Yes, **counted only** (UNMAPPED_ATTRIBUTE). It rests on **1 record in the whole stream** | Closed as **counted, not mapped**, with that caveat |
| `rel` | **No.** It occurs only in `data` records, which are rejected before parsing. REL_ELEMENTS is 0 in the subset and in the k=2000 run | **OPEN** (G1) |
| `multiline_title` | **No.** Not found in the whole stream | **OPEN** (G1) |

**Limits:**
- "Closed for this evidence" means J01 parses these shapes in the **40 tracked records, in committed tests** (DblpTypeCoverageAdversarialSpec (a), DblpTypeRulesSpec and DblpRawExtractEvidenceSpec), with 0 differences against independent expected values. That is the evidence base `22` §9 permits (corrected after `50` finding 2).
- **The k=2000 re-cut is not closure evidence.** It is not a committed test, and its checks against `18` cover only records, types, mentions, pairs, team sizes and editor-only counts. It has no per-shape check for entity references, title markup, homonym names, `ee type` or `cdate`. It shows that J01 runs cleanly on 12,027 verbatim records within the unchanged bounds, nothing more.
- The evidence is first-in-stream-order and **not representative**. It makes no claim about the whole dump, and no claim about shapes or combinations not listed here.
- G1 as a whole, and Phase 4, stay open.
