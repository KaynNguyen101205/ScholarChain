# 4F step 1b: results, acceptance of the text repair, and the H2 question for the human (orchestrator)

**Status:** steps 0, 1a and 1b are complete. **Stopped before step 2**, for the human's confirmation or revision of H2 regarding `data`, as the order `00` requires. Nothing is staged, committed or pushed, and nothing was cleaned up.

## 1. The text repair `13` (dataset-engineer report, summarized; accepted by the orchestrator's diff)

**Changes:**
- Finding 1(a): manifest `redistribution_review.basis` now names the three real places where the open DTD-license question is recorded.
- Finding 1(b): LICENSES.md gains a "Verbatim raw subset" paragraph and an open, non-blocking "DTD license note". Neither touches `unresolved_questions` or readiness.
- Finding 2: LICENSES.md "Repository samples" now says "five kinds of file" and lists `orcid-csv/` and `dblp-raw/`.
- Finding 3: manifest header "Five are registered, in four kinds".
- Finding 4: `manifest-schema.md` says the kind is now registered (order `10`).
- Finding 5: "the policy's 15 shape rules (14 FOUND; multiline_title NOT_FOUND_IN_WHOLE_STREAM, so no G1 closure may name it)".
- INFO 6: an `elapsed_seconds_note`, about 254 s from the marker to `recorded_at`.

**Orchestrator verification, observed:**
- `git diff -- datasets/dataset-manifest.yaml` against HEAD: +111/−1. The one removed line is the corrected header sentence, so the entry is otherwise additive.
- `git diff --stat -- datasets/LICENSES.md`: +7/−1.
- The hashes of the scan script, the policy and the three tracked sample files are unchanged.
- `gates/d1b-r1/`:
  - validator exit 3, "STRUCTURAL VALIDITY: PASS", output identical to the 1a baseline apart from blank lines;
  - suite exit 0, "Ran 1069 tests … OK";
  - `__pycache__`: 0.

Because the repair is text only and was verified line by line, the orchestrator accepts it by diff, as for the earlier text-only acceptances (`phase-4e/09`). The step 6 final review covers it.

## 2. What step 1b established (from `11`; verified in `12` and by the orchestrator)

**The pass:**
- One execution. Attempt marker `abd53a70…` (16:07:19Z); the execution is consumed.
- **EOF reached.** Counts are **WHOLE_STREAM**.
- **Whole-stream gzip check performed: PASSED.**
- 1,107,081,001 compressed bytes, 5,349,755,924 decompressed bytes, 231.5 s for the stream.

**Corpus counts (whole stream, 12,998,506 top-level records):**

| Type | Records | Authored | Editor-only | Neither |
|---|---|---|---|---|
| article | 4,465,337 | 4,433,694 | 14 | 31,629 |
| inproceedings | 3,980,085 | 3,974,151 | 6 | 5,928 |
| proceedings | 65,657 | 14 | 48,673 | 16,970 |
| book | 21,645 | 19,091 | 2,436 | 118 |
| incollection | 71,215 | 60,368 | 0 | 10,847 |
| phdthesis | 157,869 | 157,867 | 0 | 2 |
| mastersthesis | 27 | 27 | 0 | 0 |
| www | 4,208,861 | 4,206,055 | 6 | 2,800 |
| data | 27,810 | 25,012 | 0 | 2,798 |
| person | 0 | — | — | — |

**Authored `article` with a direct `journal` (condition 3):**
- whole stream: 4,433,692;
- raw-shape bundle: 4;
- **tracked raw subset: 3** (Coppa14, ChangFMD24, AbotGAKMCRKBACC18);
- **extract: 9,949.**

The zero-evidence blocking line did not fire.

**Artifacts:**
- Tracked raw subset `datasets/samples/dblp-raw/`: 40 verbatim records, 18,792 bytes, covering all 9 tag types present and all 14 found shapes. Declarations file: 65 character entities. Plus a sidecar.
- Extract, untracked: 70,027 records, 34,751,165 bytes. Seven types at the 10,000 cap, and `mastersthesis` 27 (all there are).
- Label: "first-in-stream-order, NOT representative".

**G1 evidence status. No closure is stated yet; that is step 5, after J01 parses these shapes.**
- **14 shapes FOUND in raw bytes, and all are in the tracked subset:** entity references, `orcid` attributes, homonym-number names, several `ee` or `ee type`, `crossref`, `journal`, an authored article with a journal, `editor`, `rel`, `cdate`, and `<i>`, `<sub>`, `<sup>`, `<tt>` in titles.
- **`cdate` rests on exactly one record in the whole stream.**
- **`multiline_title` was NOT FOUND in the whole stream** under the policy's rule. No G1 closure may name it, and it stays under G1.

**Disclosures:**
- In 1a, dataset-engineer's `ls -R datasets` listed file names under the cache (`04` I10).
- Before 1b, the orchestrator ran one directory listing of `datasets/cache/derived` (it printed `dblp`).
- Neither read any file content.

## 3. The H2 question for the human: `data`

H2 keeps `data` rejected **provisionally**. The 5 sampled `data` records are the first in stream order, so they are **not representative**. Their full field output is in `11`, "--data-records OUTPUT". In summary:

| Key | publtype | Authors (orcid) | ee | Publisher | Title (abridged) | Year |
|---|---|---|---|---|---|---|
| data/12/RajkumarGH25 | — | 3 (3) | doi 10.5281/zenodo.17393835 (oa) | Zenodo | KQ-LMPC: Koopman LMPC for Quadrotors. | 2025 |
| data/12/WuG25 | version | 2 (1) | doi 10.5281/zenodo.18005929 (oa) | Zenodo | Dataset - Precise Aggressive Aerial Maneuvers … | 2025 |
| data/12/FuDMGR26 | — | 5 (5) | doi 10.5281/zenodo.18610844 (oa) | Zenodo | Multiple Choice Questions: Reasoning Makes … | 2026 |
| data/12/DiezDW25 | — | 3 (3) | doi 10.3217/4pk9w-pc814 (oa) | TU Graz Repo | Optical Diagnostics in Epigraphy. | 2025 |
| data/12/ContiniBBIJN25a | version | 6 (6) | doi 10.5281/zenodo.17893153 (oa) | Zenodo | Seatizen Atlas. | 2025 |

Each also has `month`, `rel` and `stream` children. None has a `journal` or `booktitle`.

**Whole stream:** 27,810 `data` records, of which 25,012 are authored. The extract already holds 10,000, so a revision needs only a re-cut and no cache read.

**Orchestrator recommendation: confirm the rejection of `data`, and keep it counted.**
- The sampled records are dataset and software deposits (Zenodo or an institutional repository), not publications. The assignment's graph is publication coauthorship: README:156, and pairs "for every paper with at least two authors", README:1152.
- `publtype="version"` deposits can repeat one author set across versions. Without a version-deduplication rule, that would multiply coauthor pairs.
- Effect of confirming: no change to H2. `data` stays `UNSUPPORTED_RECORD_TYPE`, with `RECORD_TYPE_data` counted (27,810 in the full dump). The re-cut leaves it out by default.
- Alternative: accept `data` only with an explicit version-deduplication rule. That would need policy work outside 4F's current design.
- This rests on 5 records only, so it is weak evidence about the type as a whole.

## 4. Next, after the human's H2 decision

Step 2, the design consults and freeze: hadoop-engineer, domain-engineer, test-engineer, and the entity-resolution-engineer confirmation, with code-reviewer APPROVE. It needs an authorization beyond `00`, which covered steps 0 to 1b only.
