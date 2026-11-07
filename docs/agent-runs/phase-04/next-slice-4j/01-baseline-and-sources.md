# 4J planning: checkpoint, inputs and the outstanding-deliverable baseline (orchestrator, observed, read-only)

**Authority:** `00-order.txt`. **This record authorizes nothing.**

## 1. Checkpoint (offline; no fetch)

| Check | Result |
|---|---|
| Branch | `main` |
| HEAD | `c356db28efa23894bf61fb4f7a0a6973a3db1968` |
| Local `origin/main` ref | the same commit. The push is the human's report; no fetch was run |
| Index | 0 staged (`git diff --cached --name-only`) |
| Tracked changes | 0 (`git diff --name-only`) |
| Excluded local files | 626 untracked entries (`git status --porcelain --untracked-files=all`) before this planning stage: the 617 earlier exclusions (614 4G run-tree files, 3 4H raw logs), the 8 raw 4I `sbt-check*.out.txt` logs, and `phase-4i/21-order-10.txt`. All are left in place, and none was opened in this stage |

## 2. Inputs

**The assignment pin.** `~/cs441-reference/course-project` is at `a139f4a5bbd1a4b434bc017454526fd2482836a4`, and `README.md` SHA-256 is `6a0eddaddbb91435198ec868699ca99aec22ae8ee5ff515b6f7b34f18e362695` (both observed now; equal to `next-slice-4h/01` §2). Sections used:
- **Dataset portfolio, :435-451.** ORCID contributes "Researcher identifiers, works, and public affiliations" (:446). The recommended minimum portfolio is "DBLP plus OpenAlex, ORCID, and either Crossref or Semantic Scholar" (:451). ORCID "provides strong identity evidence where public identifiers are available" (:451).
- **Linkage hierarchy, :516-530.** Exact identifiers come first, ORCID among them (:520).
- **Phase 4 jobs, :1107-1199.** Job 2 asks for "one normalizer per selected dataset" (:1131). Job 7 asks for "partitioned work, author-mention, team, pair-candidate, topic, institution, and other selected enrichment files for Spark" (:1158).
- **J01-J09, :2215-2240.** J09 `GraphCandidateExportJob` maps "normalized records, match decisions, authorship, and pair candidates -> Spark-ready collaboration inputs" (:2239-2240).
- **Spark, :2249.** "The Spark pipeline must consume Hadoop outputs rather than independently reparse all raw data."
- **Deductions, :3054 and :3057.**
  - "Fewer than three actual enrichment datasets: up to 2 points lost."
  - "Spark coauthorship analytics absent or performed by collecting the graph to one process: up to 3 points lost."

**The Course HQ clarifications.**
- `phase-4h/01-course-hq-clarification.txt` is the instructor's announcement, relayed by the human. Item 1 allows OpenAlex, Crossref and ORCID subsets selected by DOI. It requires a description of:
  - the selection;
  - the integration;
  - the record-matching rules;
  - the actual coverage;
  - what each source adds to DBLP;
  - how missing or conflicting data is handled.
- `next-slice-4g/09-planning-clarifications.md` rules on two points:
  - A Phase 5 dependency means "the specific … decision named", not Phase 5 completion.
  - Preservation rejects label changes.

**Accepted handoffs reused.**
- `phase-4f/56` §4: the outstanding-items reconciliation.
- `phase-4g/38`: acceptance and the Course HQ coverage table.
- `phase-4h/12`: acceptance, including the ORCID clarification and the fixture ORCID permission.
- `phase-4i/11`: decisions D-5a to D-10 and D-G2.
- `phase-4i/14`: the post-run G2 status.
- `phase-4i/16`: the closure proposal.
- `phase-4i/20`: acceptance and the I6 record.
- The DEC-3 entry in `datasets/dataset-manifest.yaml:53-71`.

## 3. Outstanding Phase 4 deliverables at this checkpoint

**Basis:** `phase-4f/56` §4.1, updated only by later accepted slices. No row is closed here.

| Item | State after 4I | Status |
|---|---|---|
| N2, Job 2: one normalizer per selected dataset; at least three enrichment datasets | Two J02 normalizers: OpenAlex (4C) and Crossref (4G). Crossref joins DBLP through J03 and J04 (4H, 28 works). **ORCID has no normalizer.** The 4I pilot closed G2-W for the observed shape only (`phase-4i/14`) | **OPEN.** The third enrichment dataset is the open part |
| N3: abstracts and venues | unchanged | OPEN |
| N4: arXiv and Semantic Scholar identifiers | no source | OPEN |
| N5: venue and affiliation blocking inputs | unchanged | OPEN |
| N6, Job 7: J09 graph export preparation | **Not implemented.** `modules/hadoop/JOBS.md:3` says "J02 to J06 and J09 do not exist" (the J02-J06 part is stale, but J09 is still absent). `phase-4f/56` notes it was "unblocked by N1" | **OPEN** |
| N7: bounded EMR smoke-run script (infrastructure) | not implemented | OPEN |
| E2: representative maximum team size, pair expansion and blocking group | non-representative values only | OPEN |
| The integrated run of at least 100,000 DBLP works | not run | OPEN |
| The final Phase 4 code-reviewer APPROVE | not done | OPEN |
| G1 (raw DBLP shapes) | scoped by 4F | OPEN for the residual shapes |
| G2 (ORCID) | **G2-W CLOSED for the observed works-summary shape (n ≤ 2); G2-R OPEN; G2 PARTIALLY CLOSED** (`phase-4i/14`, manifest `g2_status`) | partially closed |
| New in 4I: the unresolved first-run failure of the `DblpFinalizationBreachAdversarialSpec` control case | routed to test-engineer with a hadoop-engineer consult (`phase-4i/20` §7) | OPEN; triaged in `03` |
