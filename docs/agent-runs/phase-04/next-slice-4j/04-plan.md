# 4J plan: J09 mention-level graph export preparation (N6), DBLP-only, offline (orchestrator; proposal; nothing authorized)

**Authority:** `00`. **Inputs:** `01` (baseline), `02` (ORCID, question 1) and `03` (triage, question 2).

## 1. Recommendation

**ORCID is blocked** for the deliverable that matters (N2, the third enrichment dataset).
- **The blocker** is the human decision DEC-3, with the missing input of a retained, reviewable, DOI-selected real ORCID subset (`02` §3, items 1-5).
- **No ORCID work is recommended for 4J.**

**The recommended 4J slice** is the highest-priority offline alternative: **J09 `GraphCandidateExportJob` at mention level, over DBLP pipeline outputs only.** It closes the mention-level part of N6.

**Why it ranks first among the offline alternatives:**

| Candidate | Advances | Network or cache | Rank |
|---|---|---|---|
| **J09 mention-level export (N6)** | A required Phase 4 job (Job 7, README :1158). It is the only bridge to Phase 6, because "the Spark pipeline must consume Hadoop outputs" (:2249), and Spark analytics carry a deduction of up to 3 points (:3057). It is unblocked by N1 (`phase-4f/56` §4.1). The prior assessments `next-slice-4f/01` N6 and `next-slice-4g/03` R6 found it feasible at mention level | none: tracked samples and synthetic inputs | **1** |
| Integrated run of at least 100,000 DBLP works, plus E2 figures | the README :461 scope and the Phase 4 gate | **needs dataset-cache access** (the pinned dump), which this order forbids and a later order must grant. It is better run after J09, so the run covers the export | 2 |
| Crossref `authenticated-orcid` preserved as assertion provenance (`02` row B) | ORCID evidence quality for Phase 5 | none | 3. Small, and it closes no deliverable |
| N3 OpenAlex venue and abstract fields | Job 2 detail | none | 4 |
| N7 bounded EMR smoke script | the operational requirement | none to write it, but it belongs to Phases 12-13 (`infra-engineer`), and running it is AWS work | later phase |
| N4 arXiv and Semantic Scholar | Job 3 | needs a new source | blocked |

## 2. Slice definition

**In scope:**
- One new job, **J09 `GraphCandidateExportJob`**. It reads **one completed DBLP pipeline run** (J01 `works`, J07 `teams` and `authorships`, J08 `pairs`), only through `PublicationGate` and the existing completion and finalization protocol (`JOBS.md` "Publication rule"). It writes a **Spark-ready, partitioned, mention-level export**:
  - `works`;
  - `mentions`, from the J07 authorships with `researcherId`, `resolution` and `confidence` still null;
  - `teams`;
  - `pairs`;
  - an **export manifest** with each table's schema version, row count, partition list, the upstream run IDs and completion hashes, the evidence class, the snapshot and the policy versions.
- A **versioned export-manifest contract** in `modules/core`, compiled and tested in both build variants.
- **A Spark-side reader contract test** in `sparkAnalytics` (Scala 2.12, `core212`) over a **tracked export fixture**. It covers schema checks, counts and refusals. **It includes no analytics.**
- Adversarial and contract tests under `tests/**`.
- A J09 section in `modules/hadoop/JOBS.md` covering every item in README :2194-2213, and a fix to the stale `JOBS.md:3` sentence.

**Out of scope:**
- Researcher-level edges, `coauthor-edge-v1`, `CanonicalResearcher` and match decisions. These need the Phase 5 decision on researcher identity, a specific decision under `next-slice-4g/09` §1.
- OpenAlex and Crossref topic, institution and enrichment tables. They are deferred, so **N6 stays partially open** for them.
- Any change to J01-J08 behaviour.
- S3 prefixes, EMR, AWS and dataset-cache access.
- Any Spark analytics (Phase 6).

## 3. Owners and files in scope

**Module boundaries:**
- `sparkAnalytics` depends on `core212` only.
- It reads a **tracked fixture file**, never `hadoop` code, because "batch modules exchange data only through versioned `modules/core` contracts and S3 outputs".
- The fixture carries its producing run's provenance.

| Owner | Files (proposed; final names are frozen at the 4J-A design) | Build variant |
|---|---|---|
| `domain-engineer` | `modules/core/src/main/scala/scholarchain/domain/GraphExport.scala` (new: export manifest and table descriptors); `modules/core/src/test/scala/scholarchain/domain/GraphExportSpec.scala` (new) | **Shared source, both `core` (Scala 3) and `core212` (Scala 2.12).** No version-specific root unless the design shows it is needed |
| `hadoop-engineer` | `modules/hadoop/src/main/scala/scholarchain/hadoop/` (new J09 job, mapper, reducer and partitioner if needed, plus driver or runner wiring); `modules/hadoop/src/test/scala/scholarchain/hadoop/GraphCandidateExport*Spec.scala` (new); `modules/hadoop/JOBS.md` (the J09 section, the `:3` fix) | Scala 3, `core` |
| `spark-engineer` | `modules/spark/src/main/scala/scholarchain/spark/GraphExportReader.scala` (new; reads and validates only); `modules/spark/src/test/scala/scholarchain/spark/GraphExportReaderSpec.scala` (new); `modules/spark/src/test/resources/graph-export/**` (the tracked fixture, with a provenance sidecar) | **Scala 2.12, `core212` only** |
| `test-engineer` (4J-0, the prerequisite in `03` §4) | `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/DblpFinalizationBreachAdversarialSpec.scala`, `DblpAdversarialSupport.scala` and `DblpScratchContainmentAdversarialSpec.scala` (harness hardening); a new mechanism spec (R4) in the same directory | Scala 3 |
| `test-engineer` (4J-B, 4J-E) | `tests/contracts/src/test/scala/scholarchain/contracts/GraphExportContractSpec.scala` and its vectors under `tests/contracts/src/test/resources/contracts/`; `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/GraphCandidateExportAdversarialSpec.scala` | Scala 3 |
| `entity-resolution-engineer` | **Consult only:** confirms that nothing in the export is an identity or match claim | — |
| `build-engineer` | **None expected.** If the Spark test needs a new test dependency or setting, that is a separate structural work order, and `sbt check` runs after it | — |
| `code-reviewer` | Design review, then final review. Read-only | — |
| Orchestrator | `docs/agent-runs/phase-04/phase-4j/**` records and gate copies | — |

## 4. Stages and gates

| Stage | Work | Gate |
|---|---|---|
| **4J-0** | `test-engineer`: the R4 mechanism test and the harness hardening (`03` §4). A hadoop-engineer consult audits the five module-local finalization specs. It may run alongside 4J-A and 4J-B | R4 passes after the fix; 20 consecutive isolated passes; 3 consecutive green `sbt check` runs, one alongside the dataset suite; `code-reviewer` APPROVE. **4J-C cannot be accepted before 4J-0 is** |
| 4J-A | Design consults (domain, hadoop, spark, entity-resolution). The orchestrator freezes the design: the table set, the partition column and layout, output compression, the manifest fields, the evidence classes accepted, a standalone run or the in-pipeline stage, counters and rejects | `code-reviewer` APPROVE of the frozen design. The human decides D-J1 to D-J4 (§6) |
| 4J-B | `domain-engineer`: the manifest contract. `test-engineer`: contract vectors | `core` and `core212` tests pass. `contractTests` pass. `code-reviewer` |
| 4J-C | `hadoop-engineer`: J09, its tests and `JOBS.md` | the module tests, then a local run on a synthetic input and on S2 |
| 4J-D | `spark-engineer`: the reader and the tracked fixture taken from the 4J-C S2 run | `sparkAnalytics` tests |
| 4J-E | `test-engineer`: adversarial J09 cases | an exact pass and fail report |
| 4J-F | The orchestrator runs the final integrated check. `code-reviewer` does the final review | §5 all met. APPROVE. Then human acceptance |

## 5. Measurable acceptance criteria

1. **Counts reconcile exactly with the upstream run.** Each J09 counter must equal its upstream counterpart, and the per-partition sums must equal the totals:

   | J09 counter | Upstream counter |
   |---|---|
   | exported `works` | J01 `PUBLISHED_WORKS` |
   | exported `mentions` | the J07 `authorships` line count |
   | exported `teams` | J07 `TEAMS` |
   | exported `pairs` | J08 `EMITTED_PAIR`, minus J08 `DUPLICATE` if the design keeps J08's published lines |

   This is asserted by tests on (a) a hand-checkable synthetic input with teams of 0, 1, 2, 3 and at least 10 authors, and (b) S2 (`REAL_RESERIALIZED`, 10 works).
2. **Provenance on every row.** Every exported pair carries `workId`, `year`, both mention IDs and both positions, the upstream run IDs and its source provenance. A test asserts that no row lacks them.
3. **Partitions.** Every row in partition `p` has partition-column value `p`. Rows with no value land in one documented partition. The partition list in the manifest equals the directories on disk.
4. **Mention level only.** No exported row has a non-null `researcherId`, and no `coauthor-edge-v1`, `match-decision-v1` or `researcher-v1` line exists in any output. A test asserts both.
5. **Determinism.**
   - With the same input and two RunIds, the output line multisets are equal after RunId masking.
   - With reducers 1 and 2, they are equal after masking.
   - The manifest is equal after masking.
6. **Fail closed.** J09 refuses, before any write, with a named reason, an upstream run that is:
   - incomplete;
   - revoked;
   - foreign;
   - of a refused evidence class;
   - of a mismatched snapshot;
   - missing a table.

   Nothing is published partially. The existing final-state guarantee is re-proved for J09, not inherited.
7. **The contract in both variants.** The manifest round-trips, and its refusals are equal in `core` and `core212`. `contractTests` vectors pass.
8. **Spark reads without collecting.**
   - The Scala 2.12 reader validates the schema version and counts against the manifest.
   - It refuses an unknown schema version, a count mismatch and a missing partition.
   - The test uses no `collect()` on any graph table. It counts through Spark actions only.
9. **Adversarial.** test-engineer reports exact pass and fail for:
   - a giant team;
   - Unicode names;
   - a missing year;
   - duplicate lines;
   - tampered manifest counts;
   - mixed snapshots;
   - an upstream path containing unsafe characters.
10. **The repository gate.** `sbt check` exits 0 with 0 `*** FAILED`, run alone (G-1), with any red run classified and recorded (G-2). 4J-0 must be accepted first. J09's specs use no bare `Files.walk` or `Files.list` over a live run directory (G-3), and a code-reviewer check confirms it.
11. **Documentation.** `JOBS.md` gives the J09 input format, keys and values, combiner, partitioner, reducer contract, counters, rejects, reducer count, S3 prefixes (stated as not set), compression, idempotency rule and test fixture (README :2194-2213).
12. **Review.** `code-reviewer` APPROVEs the design (4J-A) and the final delta (4J-F).

## 6. Dependencies and decisions for the human

**Dependencies:**
- the accepted J01, J07 and J08 and `PublicationGate` (4B1, 4B2 and 4F);
- the triage disposition (`03`);
- no network, no dataset-cache access, no AWS and no Terraform.

**Decisions, made before 4J-A ends:**
- **D-J1.** Accept the mention-level, DBLP-only scope, with the enrichment tables deferred and N6 recorded as partially open.
- **D-J2.** The evidence classes J09 accepts. The proposal is the DBLP pipeline's own classes. Note that downstream identifier and candidate runs refuse `REAL_RAW_EXTRACT` (4F R-3c), so the human must say whether J09 inherits that refusal.
- **D-J3.** The output format and compression for Spark. JSONL is the proposal. Choosing Parquet would require a `build-engineer` structural order.
- **D-J4.** Permission to commit the small tracked S2-derived export fixture under `modules/spark/src/test/resources/`. It holds DBLP author names, which are already tracked in S2.

- **D-J5.** Ratify gate rules G-1 to G-3 (`03` §4), and authorize the 4J-0 test-engineer order.
- **D-J6 (optional).** Authorize the bounded R0 read of excluded local evidence (`03` §4). Without it, 4J-0's R4 and the stack capture establish the mechanism instead.

**Separately, for ORCID (`02` §3):** DEC-3 and its five sub-decisions. They are needed before any ORCID slice can close N2, and they are independent of 4J.

**Not affected by this slice:** DEC-3, G2-R and all ORCID state.
