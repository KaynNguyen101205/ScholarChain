# 4H: final review APPROVE, closures, and hand-off (orchestrator)

**Order:** `00` (H-0 to H-8). **Final code review 4H-H7-REVIEW: APPROVE.** 0 CRITICAL, HIGH or MEDIUM; 4 LOW and 4 INFO.

**Who established what:**
- **Agent-observed gates and reviews** are the facts in `02`-`09`.
- **Acceptance is the human's decision.** No agent result is acceptance.

## What the reviewer verified (against the code and the gate files)

**Scope and ownership:**
- Exactly 13 tracked files are modified.
- These are unchanged, hash for hash from H0 to H7: every `Candidate*.scala`; the J01/J02 sources; all of `modules/core`; `build.sbt` and `project/*`; the 4G tools.
- No new file under `modules/hadoop/src/main`.
- Each owner wrote only in its own territory.

**Candidate isolation, by code path:**
- `CandidatePipeline.beforeAnyWrite` binds the upstreams before any directory is created.
- `openPlain` uses the unchanged `openUpstream`:
  - a Crossref source gives WRONG_SOURCE;
  - a raw J01 run gives OUTCOME_NOT_SUCCEEDED;
  - a Crossref-bound or raw-derived identifier run gives UPSTREAM_SET_INCONSISTENT.
- The tests assert that no run directory, root, manifest or job exists, and that the upstream trees are byte-identical.

**The identifier change:**
- The source and policy pairing is enforced at every site: gate, outcome reader, `checkOrigin`, job key, driver, codec, in-run check and `openIdentifier`.
- OpenAlex is the default and is unchanged (strict preservation: 0 problems).
- H-1 labels are unchanged. The H-3 derivation holds.
- **Per-run input provenance is preserved** in the completion, the manifest and the report's `runs[]`: role, source, RunId, snapshot, the three hashes, policy and class.

**The measurement:** it implements policy `0ae20590…`, as the ER A-8 review found (CONFORMS). The report holds no title or ORCID in clear.

**Independence:**
- The H2 bracket shows the five H2 files at their recorded hashes while every 4H hadoop file was still at its HEAD hash.
- H2 was recorded at 15:46:20Z; H3 started at 16:13:06Z.
- All five H2 files are unchanged at H7.
- The H5 projection rules do not weaken the comparison.

**Evidence:** records `02`, `05` and `08` match the gate files.

## Closures of the review findings

**1. LOW, retention list incomplete. Closed.** The **complete list of gate logs that contain ORCID strings**:
- `gates/h5/h5-check.out.txt`, `gates/h5/h5-focused.out.txt`;
- **`gates/h7/h7-check.out.txt`** (lines 1970, 2959 and 4753).

All come from pre-existing tests:
- the 4D identifier demo line over the tracked DBLP S2 sample's ORCID, a string already in committed Phase 3 records;
- ORCID's documentation example iD.

None is Crossref-derived. All are byte-preserved and **flagged for the human's commit decision under H-7**.

**2. LOW, H6 comparator run not bound. Closed.**
- The comparator that produced H6 `problems=0` is `compare-enrichment-report.py`, SHA-256 `ad3a83384e4e64bdd0569ad85f261fb207dded7dca4dcab6304f29241087b21d` (`gates/h6/compare-tool-v1.sha256`). It is unchanged since that run.
- Its command is in `gates/h6/compare-report.command.txt`, and its negative-control construction in `compare-report-negative.command.txt`.

**3. LOW, comparator coverage. Closed with a v2, keeping v1.**
- `compare-enrichment-report-v2.py` (`gates/h6/compare-tool-v2.sha256`) adds two checks:
  - the per-sample partition (report `partitionByRun` against expected `partition.perRun`);
  - the per-run evidence classes and upstream source, policy and class (against expected `identifierRuns`).
- **Re-run on the same three reports: `problems=0`, exit 0** (`compare-report-v2.*`).
- Its negative control, one IR-S2 work moved from J1 to QUERIED_NO_CROSSREF_GROUP in `partitionByRun` only, gives **exit 1, 2 problems**.

**4. LOW, stale gate wording. Carried as a wording follow-up, not repaired.**
- The text: `modules/hadoop/JOBS.md:777`, `:784` ("J03 reads J01 only through `openDblpExtract`") and the `IdentifierCounters.scala:25` comment. Since 4H, J03 reads J01 through `openDblpExtractEvidenceAccepting`.
- Owner: hadoop-engineer.
- Why not now: the repair would follow the final-tree H7 check and invalidate it. The human decides whether to repair before commit.

**5 to 8 (INFO):**
- **5:** H5 ran before H4-R1. `h5-check` (hadoop 1533) was therefore not on the final tree; **H7 was** (hadoop 1542 = 1533 + 9). Record `08` lists the stages by number, not by time.
- **6:** the broad `NonFatal` catch in `decideSafely`. No reachable path today. A limitation.
- **7:** `openDblpExtractEvidenceAccepting` duplicates `openDblpExtractEvidence`, as A-1 required. A future fix must touch both.
- **8:** the OpenAlex identifier runs are compared strictly, not byte for byte, because completions embed absolute run directories. This matches 4G practice.

## Delta and state

**The 4H delta:** `raw-4h-delta-paths.txt` and `raw-4h-delta.sha256`, 27 paths. They equal the H7 final snapshot (`gates/h7/h7.post.sha256`).
- 13 modified tracked files.
- 14 new files: the policy, 6 hadoop test files, 2 adversarial specs, the generator, 2 expected/vector files and 2 contract files.
- Records and gates under `docs/agent-runs/phase-04/phase-4h/` and `next-slice-4h/`.

## STATE

HEAD cd53f45c99024c4db6856ee8023feebe90e55713; 0 staged; datasets/** unchanged; the 614 4G local files are untouched.
Final review: APPROVE (4H-H7-REVIEW). ER A-8: CONFORMS. H7: sbt check exit 0 (contractTests 742, core 1486, core212 1486, hadoop 1542, sparkAnalytics 5); dataset suite 1191 OK; validator exit 3, byte-identical to 4G c6-2.
H6: enrichment report problems=0 against the frozen H2 expectations (v1 and v2); strict preservation problems=0 (regression, demo, Crossref, raw).
H7 snapshot 58b18a8dadcb490e42f7236da806e36f0f8d037e3b18d3b3316cc0679f3c08e7 (534 paths).
No acquisition, dataset-cache access, network, AWS, Terraform, staging, commit, push or cleanup.

## END STATE
