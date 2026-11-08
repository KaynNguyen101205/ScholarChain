# Phase 4 closure: dispositions of report rows 5–11, 19, 20 and 24 (orchestrator; human order `00`)

**Authority.** Human order `00` (this directory):
- "Keep the 100,000-work final-scale target."
- "Record the existing local single-JVM measurements as the baseline."
- "Carry distributed multi-size evaluation, S3/EMR evidence and Phase-5-dependent researcher outputs to their appropriate milestones with an owner, required deliverable and exit evidence."
- "For report rows 5–11, 19, 20 and 24, record the disposition against each row's actual requirement."
- "Keep instructor and Course HQ obligations open until delivered."

**Sources and conventions.**
- **Rows.** Row numbers and their requirements are those of the accepted report, `reviewed-report-adf8b12e.md` §8.
- **Assignment lines.** `A:` refers to `~/cs441-reference/course-project/README.md` at a139f4a.
- **Course HQ items.** `HQ-n` refers to `docs/agent-runs/phase-04/phase-4h/01-course-hq-clarification.txt`.
- **What "carried" means.** Carried items stay **OPEN**. A carry moves an item to its delivery milestone. It never discharges it.

| Row | Actual requirement (source) | Disposition | Milestone | Owner | Required deliverable | Exit evidence |
|---|---|---|---|---|---|---|
| 5 | J09 researcher-level graph export; J09 takes "match decisions" as input (A:1158, A:2240; ledger R6) | **Carried, OPEN.** The mention-level export is done (4J). The researcher level needs Phase 5 | Phase 5, then Phase 6 (A:1200, A:1249) | hadoop-engineer (J09), domain-engineer (export contract, both build variants), spark-engineer (reader), after entity-resolution-engineer's match decisions | A researcher-level J09 export and reader over accepted match decisions | J09 run outputs with `matchDecisions` set; reader specs; code-reviewer APPROVE |
| 6 | Blocking on venue and affiliation (A:1141); actual distinct-author counts (HQ-2); ledger R5 | **Carried, OPEN.** `blocking-key-v1` has no venue or affiliation key. Authors are mention counts only | Phase 5 | entity-resolution-engineer (policy `blocking-key-v2`), then domain-engineer and hadoop-engineer | `blocking-key-v2`, plus researcher counts from accepted resolution | Policy approved; J05 runs under v2; a researcher-count table in the Phase 5 report |
| 7 | Evaluate distributed performance at several data sizes (HQ-2) | **Carried, OPEN.** **Baseline recorded:** the local single-JVM measurements in report §7 (4F/4G: three sizes, one local JVM, calibration band missed). They do not show distributed scaling | Phase 15, Experiments A and B (A:2014-2022) | experiment-engineer, with infra-engineer and deploy-engineer | Experiment manifests and immutable raw results at several sizes on EMR, with the local baseline as the comparison | Committed manifests; raw metrics; results summary with limits; human cost approval under HQ-3 |
| 8 | Bounded EMR smoke-run script (A:1169, A:2207); S3 output prefixes; ledger R9 | **Carried, OPEN.** No script exists, and S3 prefixes are "Not set" (JOBS:20) | Authoring: Phases 12–13. Execution: Phase 14 | infra-engineer (Terraform and script), hadoop-engineer (S3 prefix parameters), deploy-engineer (approved run) | A reviewed Terraform plan and smoke script; S3 prefix parameters in the drivers | `terraform validate` and `plan` reviewed; human-approved apply; smoke-run report |
| 9 | Recommended minimum: at least 100,000 DBLP works in the integrated functional run (A:459-461). Not a Phase 4 gate item (A:1189-1198). A smaller final scale needs instructor approval (A:467). Ledger R8 | **Target KEPT by the human. OPEN.** The largest run so far is 12,027 records | The final-scale run, before Phase 15 evaluation | hadoop-engineer (R-4J-A-1), spark-engineer (F-6), human (scale and cache-access decisions) | The 100,000-work integrated functional run; its prerequisites are R-4J-A-1 on both sides, F-6 and cache access | A run manifest and outputs at at least 100,000 works, with the actual work, author and edge counts (HQ-2) |
| 10 | Report the maximum team size, the largest pair expansion and the largest blocking group (A:1155, A:1172); ledger R10 | **Partly met.** The report items are present with observed values (37, 666, 2). Representative values stay OPEN | With row 9 | hadoop-engineer | The three values from the row-9 run | Counters in the row-9 run outputs |
| 11 | DBLP parser residue: `rel` and `multiline_title` shapes (A:2243); ledger R11 | **Carried, OPEN.** Closed only for the 40 tracked raw records | With row 9, which needs dump or cache access | dataset-engineer and hadoop-engineer | Each shape parsed from a tracked raw record, or the human's acceptance of the residual | A tracked raw record per shape and a passing J01 spec |
| 19 | A larger OpenAlex sample (ledger R13); more ORCID evidence (G2-R, `phase-4i/20`) | **Carried, OPEN.** OpenAlex has 5 records. ORCID has 1 recorded iD and 11 of 12 pairs unresolved | Before Phase 16 evaluation (HQ-1 coverage) | dataset-engineer, with human acquisition orders | Acquisition orders and executed batches | Manifest entries EXECUTED; coverage tables recomputed |
| 20 | Acquisition readiness: validator global exit 3, with all four sources BLOCKED (ledger R12) | **Governance, OPEN.** It changes only by ordered decisions | Ongoing; it tracks row 19 | human and dataset-engineer | Ordered readiness decisions | Validator output after each order |
| 24 | J09 "topic, institution, and other selected enrichment files for Spark" (A:1158) | **Dependency documented; nothing implemented** (order item 3). See below | Phase 5 or 6, or earlier only by a human decision | See below | See below | See below |

## Row 24: decision and dependency (consults 4C-SE-C1, 4C-ER-C1 and 4C-HE-C1)

**No pre-Phase-5 Spark consumer.** No Phase 6 computation needs a topic or institution table before Phase 5.
- Every consumer sits behind Phase 5 work or researcher links: job 1 (A:1267-1268), job 10 (A:1321, A:2303-2307) and job 11 (A:2280-2283).
- Spark jobs 2–9 use no topic or institution data.

**Attaching to DBLP works needs a new label.** Attaching OpenAlex topics or institutions to DBLP works through J04 DOI groups is a work-level co-reference decision, and no current policy label permits it. The relevant rules:
- the 4E consumption sentence (`next-slice-4e/09`:73);
- JOBS:955 in the closure tree (JOBS:943 at checkpoint b0b05c77);
- `orcid-doi-listing-join-v1` §8.1 and §5.4.

So attachment needs a new entity-resolution label (outline: `dblp-openalex-doi-attachment-v1`, topics only) approved by the human. Attaching institutions to authors is Phase 5 only.

**Every option needs a contract expansion.** Every export option, including a source-keyed passthrough and the identity-free DBLP `venues` table, needs an expansion of `graph-export-manifest-v1`. That contract pins:
- the table set (GraphExport.scala:118, :479);
- a DBLP-only source (:465);
- a single upstream (:915);
- year-only partitions (:129).

The expansion is domain-engineer work in both `core` and `core212`, and no such expansion is approved.

**Evidence today.** It is tiny:
- 14 topics, 6 institutions and 40 associations over 5 OpenAlex pilot works, all from S2;
- 5 DBLP–OpenAlex DOI groups.

**What is needed, in this order:**
1. The human scope decision.
2. If the tables are to be attached to DBLP works: the entity-resolution label.
3. The domain-engineer contract expansion, in both variants.
4. The hadoop-engineer J09 input change.
5. The spark-engineer reader.

The first candidate, if the human approves an expansion, is the identity-free DBLP `venues` table from the J01 run J09 already reads.

The row stays **OPEN** as an instructor requirement (A:1158), owned at Phase 5 or 6 unless the human orders earlier work.
