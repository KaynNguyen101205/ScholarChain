# TE-G4-2 report: independent result check of the G4 attempt-2 cohort outputs (test-engineer)

STATUS: COMPLETE
OWNER: test-engineer
WORK ORDER: TE-G4-2, docs/agent-runs/phase-06/integration-02/22-te-g4-result-check-order.txt (orchestrator record 22; authority record 00 "test-engineer: independent tests and result checks")

## Verdict

For both cohorts, I recomputed the results from the bound inputs alone. They match the materialized attempt-2 outputs exactly, with **0 differences**:
- **Edge set:** complete in both directions (0 missing, 0 extra).
- **Edge fields:** weight, firstYear, lastYear and supportingWorkIds all match.
- **Evidence:** the evidence rows are exactly the kept contributions, with no duplicates.
- **Per-row tables:** every mention-pair candidate, work-inclusion row and canonical-authorship row matches.
- **R4:** the summaries show 280/280 (B2) and 14/14 (4e) verified edges, and both failing-evidence tables have 0 rows.

The checker has negative controls: all 9 planted output mutations were detected.

The one gap is a counting convention. My count of unresolved-endpoint candidates by endpoint status differs from the implementer's figure only because we define the count differently. It reconciles exactly (section 5).

## 1. Method (independent of ScholarChain code)

1. **Pins.** I checked the frozen delta `16-g4-refrozen-files.sha256` before and after the work: 21/21 OK both times. HEAD was `b8d56b0521e9d3559d5b7f8623dd1fe67e3408d4`, and `integration-01/commit.txt` was `512d87f5…d1e4` before and after.
2. **Materialized outputs, read-only.** `Dump.java` uses plain Spark 3.5.8 jars only; no ScholarChain classes are on the classpath. It runs with `local[1]`, with the Spark temp directory under te-g4-2. It reads the parquet tables listed below in place and writes sorted JSON lines to `te-g4-2/dump/<cohort>/`.
   - Graph tables: coauthor-edges, edge-evidence, mention-pair-candidates, work-inclusion, unresolved-mentions, canonical-authorships, mention-evidence and rejected-records.
   - R4 tables: edge-verification and failing-evidence.
3. **Independent recompute (`recompute.py`, Python stdlib, `python3 -I`).** The script works from the bound inputs only.
   - **Binding.**
     - J09 manifest SHA-256: B2 matches record 01. 4e also matches record 01 (`1153418f…9256`).
     - J09 files: every listed file was re-hashed and its size checked, with no mismatch. There were no unlisted part files and no missing listed files (B2 211 files, 4e 35 files).
     - J11 completion SHA-256 equals record 01 for both cohorts. Every AUTHORSHIPS file was re-hashed against the completion.
     - The completion's DBLP_EXTRACT upstream equals the J09 `run.upstream` for both cohorts.
   - **DBLP projection (`dblp-source-projection-v0`).** I applied it from its rule text in integration-01 record 20 §2:
     - per-row `provenance.sources` count and type;
     - snapshot binding against the DBLP_EXTRACT and SOURCE_NORMALIZE upstreams;
     - a NON_DBLP_ROW_IN_EXPORT check, then the duplicate, unexpected, work-mismatch and missing checks.
     - A null resolution becomes UNCOVERED.
   - **Mention and pair integrity, my own checks.**
     - Mentions: null or duplicate mentionId, work not in the export, year differing from the work's year. I also cross-checked works[].authors against the authorships table.
     - J08 pairs: self-pair, dangling mention, year mismatch, duplicate after normalization.
   - **G4, from record 00 §2:**
     - Candidates are all unordered mention pairs within each work (mentionIdA < mentionIdB). Each is matched to its normalized J08 pair.
     - Status precedence: on excluded work, then unresolved endpoint (any non-ACCEPTED status), then canonical self-pair, then kept.
     - Kept candidates are consolidated per (work, canonical pair) into contributions.
     - Edges are built per window: work year in [start, end], weight = distinct works, and first and last year taken over those works.
4. **Comparisons.**
   - Edges: full set equality on (window, researcherA, researcherB), and field equality for every edge.
   - Evidence: each row must be a kept candidate of its edge. The rows' mapping fields must equal the J11 rows, and workYear and j08PairPresent must match. The 8 lineage fields must equal the bound IDs. workMentionPairCount must equal the size of the contribution. The (work, pair) set must equal the contributions, with no duplicates.
   - Candidate table: row-by-row equality on status, resolutions, canonical pair and j08PairPresent.
   - Work-inclusion: equality on mention and non-ACCEPTED counts, coverage, status, reasons, distinct researchers, year, and the per-status mention-ID lists.
   - R4: the summary counts against my figures, edge-verification edgeIds equal the edge table, and the failing-evidence table must be empty.
5. **Canonical authorships (`authcheck.py`).** I compared the (work, researcher) → supporting mentions map with the ACCEPTED J11 DBLP rows. It is equal for both cohorts: B2 115 rows over 113 researchers, 4e 12 rows over 12 researchers.
6. **Negative controls (`mutate.py`).** These run on copies of the B2 dumps under `te-g4-2/mut/`, never on the real outputs. The mutations were:
   - edges: drop one, add an extra, weight + 1, lastYear + 1;
   - evidence: drop a row, duplicate a row, wrong resolutionRunId;
   - candidate status flip;
   - work coverage flip.

   All 9 were DETECTED (1–2 differences each).

## 2. Commands and exit codes

All commands ran from `tests/target/phase06-int/te-g4-2/`. Only one sbt ran, and no other sbt was running.

| # | Command | Exit | Output |
|---|---|---|---|
| 1 | `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 -batch "export sparkAnalytics/Test/fullClasspath"` | 0 | 01-export-cp.log; I kept the jar entries only, in jars.txt |
| 2 | `java (JDK 17) -cp <jars> Dump.java dump/b2 …` | 0 | dump-b2.log: edges 280, evidence 281, candidates 666, work-inclusion 100, unresolved 199, canonical-authorships 115, mention-evidence 314, rejected 0, r4 edge-verification 280, r4 failing 0 |
| 3 | `java … Dump.java dump/4e …` | 0 | dump-4e.log: 14, 14, 38, 10, 13, 12, 25, 0, 14, 0 |
| 4 | `python3 -I recompute.py b2 <J09 B2> <J11 B2> 1973 2025 dump/b2 recompute-b2.json` | 0 | recompute-b2.log, recompute-b2.json (sha256 c5f5b2e9…7311) |
| 5 | `python3 -I recompute.py 4e <J09 4e> <J11 4e> 1983 2022 dump/4e recompute-4e.json` | 0 | recompute-4e.log, recompute-4e.json (sha256 9ef729ee…dbd6) |
| 6 | `python3 -I mutate.py dump/b2 mut <J09 B2> <J11 B2>` | 0 | mutate.log: detected 9/9 |
| 7 | `python3 -I authcheck.py {b2,4e} …` | 0 | authcheck.log: equal True, True |
| 8 | `sha256sum -c 16-g4-refrozen-files.sha256` (before and after) | 0 | 21 OK both times; `git status --porcelain` showed 20 entries, the same set as at the start; the index was empty |

Checker hashes: recompute.py `e8c7ab84…0b`, mutate.py `09105323…4b`, authcheck.py `2f14aec1…41`, Dump.java `27b791e7…0b`.

Materialized manifests are unchanged and match the R4 summaries' `manifestSha256`:
- B2: `9a0ee7be…dcf5f`
- 4e: `ac3fe39c…b147`

## 3. Per-cohort recomputed counts

Units: "candidates" are mention-pair candidates, "contributions" are (work, canonical pair) units, and "edges" are canonical edges.

| Quantity | B2 (1973–2025) | 4e (1983–2022) |
|---|---|---|
| Works / mentions / J08 pairs (distinct normalized) | 100 / 314 / 666 (666) | 10 / 25 / 38 (38) |
| J11 AUTHORSHIPS rows; projection | 20475; MATCHED 314, EXCLUDED OPENALEX 20161, every error class 0, MISSING 0 | 44; MATCHED 25, EXCLUDED OPENALEX 19, errors 0, MISSING 0 |
| Mention status ACCEPTED / UNRESOLVED / CONFLICT / REJECTED / UNCOVERED | 115 / 77 / 6 / 16 / 100 | 12 / 7 / 0 / 0 / 6 |
| Integrity-rejected mention or pair works; works excluded | 0 / 0; 0 | 0 / 0; 0 |
| Incomplete works (≥1 non-ACCEPTED mention); coverage | 78; RESOLVED_SUBSET 78, COMPLETE 22 | 9; RESOLVED_SUBSET 9, COMPLETE 1 |
| Works outside window | none | 3: Shenkman73 (1973), Gianfagna78 (1978), Ruehli81 (1981), each with 1 mention, so 0 candidates |
| Candidates, total | 666 | 38 |
| — kept | 281 | 14 |
| — unresolved endpoint | 385 | 24 |
| — canonical self-pair | 0 | 0 |
| — on excluded work | 0 | 0 |
| Unresolved candidates by endpoint-status pair | UNC+UNC 155, ACC+UNR 87, UNR+UNR 51, REJ+UNC 30, ACC+CON 19, REJ+REJ 13, UNC+UNR 13, REJ+UNR 6, CON+UNR 6, CON+CON 2, ACC+UNC 2, ACC+REJ 1 | ACC+UNR 20, UNR+UNR 3, UNC+UNC 1 |
| Candidates without J08 pair / J08 pairs not a candidate | 0 / 0 | 0 / 0 |
| Contributions / consolidations | 281 / 0 | 14 / 0 |
| Contributions in window / outside | 281 / 0 | 14 / 0 |
| Canonical edges; total weight; weight histogram | 280; 281; {1: 279, 2: 1} | 14; 14; {1: 14} |
| Researchers on edges; canonical-authorship researchers | 97; 113 | 10; 12 |

The B2 weight-2 edge is `ce1:604e51ed1eb07be17f47f4100c0a5cee`:
- researcherA `scr1:f52539a4…`, researcherB `scr1:f9a70ee6…`;
- firstYear 2022, lastYear 2023;
- supporting works `dblp:conf/dac/DuanWLL0ZM22` and `dblp:conf/dac/JiangMGLLLJZ23`.

## 4. Set comparison with the materialized outputs

| Check | B2 | 4e |
|---|---|---|
| Edge set: missing / extra (completeness; CR-G4-1 INFO 5) | 0 / 0 | 0 / 0 |
| Edge field differences (weight, years, works) | 0 | 0 |
| Duplicate edges or edgeIds; non-canonical order; window fields | none | none |
| Evidence rows = kept contributions (281 / 14); missing / extra / duplicate | equal; 0 / 0 / 0 | equal; 0 / 0 / 0 |
| Evidence mapping, year, J08, lineage (8 fields), workMentionPairCount | 0 differences | 0 differences |
| Candidate-table row differences (666 / 38 rows) | 0 | 0 |
| Work-inclusion differences (100 / 10 rows) | 0 | 0 |
| Canonical-authorships map | equal | equal |
| R4 summary | PASS; edgeTableRows = total = verified = 280; failed 0; orphan keys 0; evidenceRows 281; failingEvidenceRows 0; violations []; 13/13 lineage roles and 2/2 content pins passed | PASS; 14 = 14 = 14; 0; 0; 14; 0; []; all passed |
| R4 edge-verification table | 280 rows, all VERIFIED, edgeIds equal the edge table | 14 rows, all VERIFIED, equal |
| R4 failing-evidence table | 0 rows | 0 rows |
| rejected-records table | 0 rows | 0 rows |

## 5. Comparison with the implementer report (record 21), read after my figures

Everything agrees: works, mentions, J08 pairs, statuses, incomplete 78/9, kept 281/14, unresolved 385/24, self-pair 0, on excluded 0, consolidations 0, edges 280/14, weight 281/14, evidence 281/14, R4 280/280 and 14/14, and the 3 out-of-window 4e works.

The only difference is a counting convention:
- Record 21 reports "by endpoint status UNRESOLVED/CONFLICT/REJECTED/UNCOVERED" as 163/27/50/200 (B2) and 23/0/0/1 (4e). That counts the candidates having at least one endpoint of a status.
- My per-endpoint count is 214/29/63/355 (B2) and 26/0/0/2 (4e).
- Recomputing record 21's definition from my status-pair table gives exactly 163/27/50/200 and 23/0/0/1.
- So this is not a defect. Readers should note which definition each figure uses.

Record 01 mentions only the 1973 work as being outside the 4e window. Both the recompute and record 21 find 3 such works, and none of them affects any pair.

## 6. Failures and owners

None. No production defect was found, so no owner is named.

FILES CREATED (all git-ignored, under tests/target/phase06-int/te-g4-2/): Dump.java, recompute.py, mutate.py, authcheck.py, cp.txt, jars.txt, 01-export-cp.log, dump-b2.log, dump-4e.log, dump/{b2,4e}/*.jsonl and *.schema.txt, spark-tmp/, recompute-{b2,4e}.json and .log, mut/ (9 mutated copies and their result JSON), mutate.log, authcheck.log, te-g4-2-report.md
FILES MODIFIED: none. No source, test, docs or `integration-01/commit.txt` file was touched. Nothing was staged or committed. Running `sbt export` loads the build and may refresh ignored target/ output; that is not authored source.
COMMANDS RUN: see section 2.
TEST RESULTS:
- B2: 0 differences.
- 4e: 0 differences.
- Negative controls: 9/9 detected.
- Canonical authorships: 2/2 equal.
VALIDATION RESULTS:
- Pins: 21/21 before and after.
- commit.txt hash unchanged.
- Bound-input hashes all match records 01 and 21.
- `sbt check` was not run. This order is a read-only result check, and the orchestrator owns the final gate.

ASSUMPTIONS:
- I applied the projection rule from record 20 §2. Precedence 5 ("NON_DBLP_ROW_IN_EXPORT") is implemented as stated there.
- "Unresolved" in record 00 §2 means any non-ACCEPTED status, including UNCOVERED, which is null in J11.
- I compared edges by key, not by edgeId value. I did not recompute the edgeId hash scheme, but I checked its uniqueness and that it is consistent between edges and evidence.

RISKS (residual):
- The real data has 0 canonical self-pairs, 0 within-work consolidations, 0 integrity-rejected rows and 0 excluded works. Those branches therefore have no real-cohort exercise; only fixtures cover them.
- The cohorts are small: 280 and 14 edges, one window each.
- I did not independently check the out-of-scope metric tables (components, communities, bridge, paths).
- The AQE-on deep-iteration gap (CR-G4-3 finding 2, record 21) is untouched by this check.
- The convention difference in section 5 should be made explicit in any acceptance package.

MANUAL ACTION REQUIRED: none.
BLOCKED-ON OWNER: none.
BLOCKED-ON EVIDENCE: none.
NEXT GATE: the orchestrator's final `sbt check`, final review and package (record 01 routing step 6), then owner acceptance.
