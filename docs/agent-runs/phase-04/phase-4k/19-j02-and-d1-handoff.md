# 4K handoff: J02 ORCID normalizer, the D-1 private comparison, and the remaining J03/J04 work (orchestrator; human order `17` item 5)

**Status.** This is one reviewed handoff (review verdict in §8).

- Order A (J02) is APPROVED (record `18`).
- Order B (D-1) ran once and reports **MATCH**.
- No network request was made, and no retry, staging, commit or push took place.
- HEAD is `27ec5676484d3271131636e5fd6297ff1f773872`, with 0 staged.
- The 644 exclusions are preserved.
- The tracked tree still matches `gates/tree.4k-package-r9.sha256` exactly (0 mismatches).

## 1. Record 16 accepted; attribution

- **Record 16.** The human accepted it within its stated scope, and acknowledged the cache-directory traversal as a process deviation.
- **Attribution.** The human's wording is now in `datasets/dataset-manifest.yaml:554`, `datasets/LICENSES.md:151` and `datasets/samples/README.md:97`: "Source: ORCID public works summary. The project retained this minimized projection under the owner's recorded DEC-3 and K-3c(a) decisions. See the project's scoped terms assessment."
- **Hash-bound wording, superseded.** Record `16` is hash-bound, and line 134 still quotes the old wording ("used under the ORCID Terms of Use"). This record and record `18` supersede that text.
- **Preserved by pin.** The historical order (`8bf5dcda…`) and the capture script (`7cab3fa3…`) are kept unchanged. Execution status comes from the manifest and the post-run records.

## 2. Order A: the J02 ORCID normalizer (record `18`)

- **Entry path.**
  - It uses the normal `SourcePipeline`, with the source-run completion and the `openSource(ORCID)` gate.
  - Input form `orcid-works-input-v1` is built by `OrcidWorksInput.line(holder, bodyBytes)`.
  - Output: `orcid-work-claim-v1`, one claim per work summary, produced through the contract helpers.
  - Provenance: `ORCID`, the snapshot, the holder, the run ID and `orcid-works-slice-v1`.
- **Accounting.** J02 restates no acquisition accounting; that stays with the capture batch record and the manifest.
- **Claim records J02 emitted from the registered fixture: exactly 1** (1 record read, CLAIMS 1, PUBLISHED_CLAIMS 1).
  - That claim matches test-engineer's frozen, independently derived expectation on all 13 fields: expectation `17b02253…`, frozen before J02 existed (oracle `727ec3a1…`, pin `0676fb29…`).
- **SYNTHETIC coverage**, labelled as such: NONE, ONE, MALFORMED and CONFLICT DOIs, an empty list, and the CLIENT, HOLDER_OWN_ID, OTHER_ORCID_ID and ABSENT kinds, plus IMPLIED, non-public, echo mismatch, ordinals, redacted DOI, forbidden keys, the error envelope and the review fixes F1, F2 and F5.
- **Existing behaviour preserved.** The OpenAlex and Crossref behaviour is unchanged. Four adversarial tests were re-targeted because ORCID is now supported; nothing was weakened.
- **Gate r9** (`gates/check-j02-r9/`):
  - `sbt check` exit 0, 0 FAILED: contractTests 912, core 1737, core212 1737, hadoop 1802, sparkAnalytics 97;
  - 1 test canceled, the known permission test;
  - dataset suite 1489 OK;
  - validator STRUCTURAL PASS, with the batch still NOT_EXECUTABLE and CONSUMED;
  - cohort MATCH, oracle `--check` OK, all pins OK.

## 3. Order B: the D-1 private comparison (record-01)

- **Harness.**
  - `modules/hadoop/target/4k-d1/he3/src/OrcidD1ReviewHarness.scala` (`fc24388d…`), launched by `run-d1.sh` (`b5fbd08a…`).
  - The compiled classes and the J02 sources were hashed immediately before the run (`gates/d1-run/pre-run.txt`): J02 `aa5e8447…` and `92d9bf39…`, the approved r9 sources.
  - code-reviewer reviewed it read-only twice. Its findings H1-H5 were fixed. A synthetic rehearsal ran on the identical launcher and logic, differing only in the constant block. The reviewer then gave **APPROVE TO RUN**.
- **Run.** The orchestrator ran it once, offline (`unshare --net`, JDK 17), at 2026-11-07T21:45Z.
- **Private input.** The harness opened one private path by exact name: `datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1/record-01.body`. Its integrity pin was verified first (11,188 B, sha256 **MATCH** `cd5a2699…`).
- **Anchors.** They were recomputed from the tracked selector: count 29, digest MATCH.
- **Equal run settings on both sides.**
  - Same snapshot `orcid-works-anchor-2026-11-07`, split size, 2 reducers and evidence class.
  - **The same run ID**, with two run roots, so provenance is byte-identical.
  - Real side: `OrcidWorksInput.line(holder, record-01.body)`. Projection side: the registered projection `5613beff…`.
- **Comparison rule** (`orcid-d1-comparison-v1`, fixed in advance):
  - Real-side claims whose `joinableDoi` is one of the 29 anchor DOIs are compared with the projection-side claim.
  - Cardinality must be exactly 1 on both sides.
  - Every contract field is compared except `putCodeOrdinal`, which is excluded by the contract's rule: the ordinal numbers summaries within the record J02 reads, so it is not stable between the full body and the projection.
  - Provenance is compared byte for byte through `Provenance.write`.
- **Result (counts-only stdout, `gates/d1-run/d1-run.stdout.txt`, sha256 `2202d0eb…`; exit 0).**
  - Both runs SUCCEEDED.
  - The real body passed the stricter F1 echo rules: REFUSED_* all 0, REJECTED 0.
  - Real side: INPUT 1, ACCEPTED 1, **CLAIMS 4** (all DOI status ONE). Projection side: CLAIMS 1.
  - Selection: real anchor claims **1**, projection claims **1**, sidecar kept **1**.
  - **All 12 compared fields and provenance: MATCH.** `putCodeOrdinal` is EXCLUDED.
  - Comparison table: 13 rows, sha256 `dd8391b6ffe6060c2cd59233fc87c91a5a033dd0dd1552220afead79ec6333b2` (any all-MATCH run gives this digest).
  - **RESULT: D-1 MATCH.**
- **Containment (exact names only, `gates/d1-run/containment-post.txt`):**
  - `/tmp/hadoop-*`: absent before and after.
  - `~/.ivy2`, `~/.m2` and `/tmp/hsperfdata_*`: unchanged.
  - No `hs_err` crash file in the repository root or `he3`.
  - The stdout holds 0 iD-shaped and 0 DOI-shaped strings.
- **Private derived files (the listed private review copy).** Every derived file is inside **`datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1-d1-review/`**, which is owner-only (umask 077):
  - both input lines;
  - both run roots;
  - all J02 outputs, including the 3 non-anchor claims;
  - the Hadoop scratch;
  - the JVM temp;
  - the console log;
  - the comparison table.

  The issued order's deletion step covers "the batch directory and any listed private review copy". This is that listed copy. Nothing from it entered Git or a transcript.

## 4. Coverage, with units and denominators

Every entry without an observation stays **unresolved**.

| Figure | Value | Unit and denominator |
|---|---|---|
| J02 claim records from the registered fixture | **1** | claim record, from 1 record read |
| Retained work summaries in record 01 | **1 of 4** | work summary; the real side gave 4 claims |
| Distinct matching anchor DOIs | **1 / 29** | anchor DOI in the frozen scope |
| Distinct DBLP works represented | **1 / 29** | DBLP anchor work (1:1 with anchor DOIs) |
| Eligible (iD, anchor DOI) pairs observed | **1 / 12** | pair. **Exact denominator 12**, rule `orcid-anchor-pairs-v1` (`datasets/scripts/count_orcid_anchor_pairs.py`, tested): distinct (normalized iD, normalized anchor DOI) where an assertion in the five pinned inputs places that iD on that anchor DOI's work. Each of the 12 cohort iDs has exactly 1 such pair, over 7 of 29 anchor DOIs. The observed pair is the record-01 holder's one counted pair. The 14 eligible iDs have 14 pairs, over 8 of 29 |
| iDs observed | **1 / 12** | cohort iD |
| iDs stopped | **1 / 12** | record 02, `BODY_OVER_CAP`; **unresolved** |
| iDs skipped | **10 / 12** | records 03-12, `AFTER_STOP`; **unresolved**, no observation |
| **iDs unresolved** | **11 / 12** | |
| D-1 comparisons | **1 claim pair**, 13/13 compared rows MATCH (12 fields + provenance), 1 excluded | contract field |

## 5. Remaining work: J03/J04 DOI joins and after

1. **J03.** Index `orcid-work-claim-v1` by `joinableDoi` and the holder iD. Today `IdentifierObservations.acceptedSources` does not accept ORCID runs; that is unchanged by design and is the J03 entry point to extend.
2. **J04.** Group the ORCID claims with the DBLP, Crossref and OpenAlex assertions on the same DOI.
   - No researcher iD is minted.
   - MALFORMED is reported separately from "not listed" (record `06` §8, review finding 8). CONFLICT is reported separately too (`next-slice-4k/01` §3.5).
   - The listing outcomes follow the D-9 rules: provider-stated, and never an identity claim.
3. **Coverage tables.** Per tier and per work, in (holder iD, anchor DOI) units, as above.
4. **Tracking the normalized claims.** These are J02's output on the tracked projection. Not tracked yet.
5. **Deletion step, for the human by 2026-11-30 23:59 America/Chicago.** It covers:
   - the batch directory `datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1/`;
   - the listed review copy `…-b1-d1-review/`.
6. **Further capture.** Record 02 showed at least one holder list over the 1 MiB cap. More real ORCID evidence needs a separate human cap decision and a new batch.

**The smallest next step:** an offline hadoop-engineer work order that extends J03 to accept ORCID runs and index claims by `joinableDoi`. It would be tested on SYNTHETIC inputs and the J02 output from the registered projection.

## 6. Deviations and carried items

- **test-engineer, sbt runs.** Its first 4 sbt runs used JDK 21 without the offline flag. The logs show no download or resolution activity. The gate-of-record runs used JDK 17 offline.
- **Writes to the session scratchpad,** outside the repository: test-engineer's oracle mutant copies, and copies of three tracked dataset files. No new private data.
- **Orchestrator.** One check command I composed included a listing of `datasets/cache/orcid/`. The permission classifier blocked it before it ran, and later checks used explicit paths only.
- **Excluded from any commit proposal** (they hold the holder iD), alongside the 644 exclusions:
  - `gates/dse8/replay/`;
  - `gates/j02-te1j/frozen.{bak,v1,v2,v3}.json` and `print*.log`.
- **Residual from review F1.** The real body now confirms the exact echo form for record 01 only.
- **Still open:** the 100k prerequisites (record `04`).
- **Retention.** The cutoff is **2026-11-30 23:59 America/Chicago**. The deletion of the batch directory and the review copy comes to the human for approval.

## 7. Review

code-reviewer reviewed this handoff. The verdict is recorded in §8.

## 8. Review verdict

**code-reviewer: APPROVE.** It verified all of the following:
- every count, cardinality, gate figure and coverage denominator matches the evidence;
- D-1 meets every requirement of order `17` item 4;
- record 19, record 18 and `gates/d1-run/` contain 0 iD-shaped and 0 DOI-shaped strings;
- the deletion scope matches the pinned order's `deletion_step`.

Its findings and how each was handled:
- **G1** (a citation): fixed in §5.
- **G2** (section pointers): fixed by this section.
- **I1** (the pair statement): applied in §4.
- **I2:** `modules/hadoop/target/4k-d1/` (ignored) holds the harness, its classes and the SYNTHETIC rehearsal tree. None of it is private data, and it is eligible for cleanup. Cleanup is a separate human decision.

No HUMAN-STOP.
