# 4G: acceptance verification, recorded acceptance, and the Course HQ coverage table (orchestrator)

Order: `37` (human, verbatim).

## 1. Pre-acceptance verification (orchestrator, observed, read-only; no drift)

| Check | Result |
|---|---|
| HEAD, branch | `f529c2beafe9487f9ffb14d689ad8dc97168b265`, `main` |
| Index | 0 staged paths (`git diff --cached --name-only`) |
| Archive SHA-256 against `36` | `31f5bfd32cd2196da5737adf3b46a9d31d16ea624d1183c1524eb7570e8ac418`, equal |
| Archive repository members against the live files | 1,694 of 1,694 equal, 0 drift. The only live 4G evidence file not in the archive is `36`, which is written after the build by design |
| 4G delta (`raw-4g-delta.sha256`, 64 paths) | `sha256sum -c`: all OK. The delta path set is recomputed from git and is unchanged |
| C6-2 snapshot (`gates/c6-2/c6-2.post.sha256`, 520 paths) | `sha256sum -c`: all OK. The record copy is byte-equal to the `target/` original |
| Samples | part-01 `0835aa50…28ea`, meta `1af57d81…a132`, provenance `0d931f36…ef2f`: equal |
| Capture script and transport | `28b848f1…752d`, `6feee7b0…16ea`: equal |
| Frozen design `16`, `17`, `18` | `b1da49d2…8a99`, `e06c167b…9979`, `cfdf38c2…3290`: equal |

## 2. Recorded acceptance (human)

**The human accepted** the scoped offline 4G-A, 4G-B and 4G-C delivery of the standalone Crossref J02 normalizer (`37`). The acceptance was conditional on the verification above, which found no drift.
- **Phase 4 remains open.**
- **Wording follow-up, carried:** the stale test title at `CrossrefTextRepairSpec.scala:116` and the header comment at :12-14 (review 2, INFO 1). Owner: hadoop-engineer. Not repaired here.

**Who established what:**
- **Agent-observed gates** are the facts in `22`-`36`. Agents or the orchestrator ran them, and code-reviewer APPROVE is a reviewer verdict.
- **Acceptance is the human's decision** in `37`. No agent result is acceptance.

## 3. Course HQ coverage table

Scope:
- Every figure comes from retained offline evidence: tracked files, `gates/` copies, or retained run outputs.
- "Orchestrator count" means the orchestrator read retained files to produce the figure. That count is not a gate.
- The cohort is **not representative**, and no figure is a coverage, match-rate or linkage-yield measurement (`crossref-doi-cohort-v1.json` statements).

### 3.1 DBLP samples behind the 33-DOI cohort

**The two samples** (`datasets/sampling-policy/crossref-doi-cohort-v1.json` `inputs`):
- **S1** `dblp-raw-verbatim-subset-v1`: `datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml`, 40 records, ISO-8859-1;
- **S2** `dblp-real-prefix-subset-v2`: `datasets/samples/dblp-real/dblp-real-sample.xml`, 10 records, UTF-8.

| # | Figure | Unit | Sample definition | Num. | Den. | Source |
|---|---|---|---|---|---|---|
| D1 | Records read | record | S1 | 40 | — | `tests/adversarial/hadoop/src/test/resources/expected/dblp-types-raw.expected.json` (`e16d1eb1…`) `counters.J01.ScholarChainIngest.INPUT` |
| D2 | Accepted DBLP works | distinct `workId` | S1, J01 `dblp-slice-v2` | 32 | 40 records | same file, `ACCEPTED`; 32 distinct `records[].workId` with decision ACCEPTED (orchestrator count) |
| D3 | Rejected records | record | S1 | 8 (5 `data`, 3 `www`) | 40 | same file, `REJECTED`, `rejectedPerTag` |
| D4 | Accepted works with a valid DOI | distinct `workId` | S1 accepted | 24 | 32 | same file, `ScholarChainDblp.DOI_POPULATED` = 24; `DOI_NOT_SHAPED` = 8; `MULTI_DOI_WORK` = 0 |
| D5 | Records read | record | S2 | 10 | — | `gates/c5-3/c5-after-3/real-r1/runs/…/run-outcome.json` (run `run-49…0a01`), `ScholarChainIngest.INPUT` |
| D6 | Accepted DBLP works | distinct `workId` | S2, J01 | 10 | 10 records | same, `ACCEPTED` = `PUBLISHED_WORKS` = 10; `DblpExtractJob/output/works`, 10 lines, 10 distinct (orchestrator count) |
| D7 | Accepted works with a valid DOI | distinct `workId` | S2 accepted | 5 | 10 | same, `DOI_POPULATED` = 5; non-null `doi` on 5 works lines |
| D8 | Overlap of S1 and S2 | `workId`, DOI | S1 accepted against S2 accepted | 0 `workId`s, 0 DOIs | — | orchestrator count over D2 and D6; `next-slice-4g/06-addendum-1.md` §3 "overlap 0" |
| D9 | **Accepted works, both samples** | distinct `workId` | S1 ∪ S2 | **42** | 50 records | D2 + D6 − D8 |
| D10 | **With at least one valid DOI** | distinct `workId` | S1 ∪ S2 accepted | **29** | 42 | D4 + D7 − 0 |
| D11 | DOI-shaped `<ee>` values | DOI string, lowercased | all records, cohort rule | 34 distinct: 29 in S1 and 5 in S2 | — | `06` §3; orchestrator recount: 29 occurrences and 29 distinct in S1, 5 and 5 in S2 |
| D12 | Duplicate DOIs | DOI | within S1, within S2, across | 0, 0, 0 | — | orchestrator recount (D11) |
| D13 | DOIs from rejected records | DOI | S1 `data` records, rejected UNSUPPORTED_RECORD_TYPE | 5 | 34 | orchestrator recount: 4 under `10.5281` and 1 `10.3217` |
| D14 | The pilot DOI excluded | DOI | `10.1145/3489517.3530546` on `dblp:conf/dac/DuanWLL0ZM22` (S2) | 1 | — | policy `cohort.excluded_doi`; queried in the Phase 3H API pilot (`datasets/dataset-manifest.yaml`:220, :267) |
| D15 | **Cohort queried** | DOI | D11 − D14 | **33** | — | policy `cohort.size` and SHA-256 `98fda0e0…e673`. Of these, 28 are from accepted works (D10 − D14) and 5 from rejected `data` records (D13) |

### 3.2 Crossref capture and the J02 comparison (two separate results)

| # | Figure | Unit | Sample definition | Num. | Den. | Source |
|---|---|---|---|---|---|---|
| C1 | **Matching DOI responses kept** | DOI | cohort D15 | **28** | 33 | `crossref-doi-cohort-2026-11-04-b1.meta.json` `accounting.records_kept`; `provenance.jsonl`, 28 `RECORD_KEPT` |
| C2 | **NO_MATCH** | DOI | cohort D15 | **5** | 33 | `meta.json` `accounting.no_match`. All 5 are the D13 `data`-record DOIs (orchestrator join) |
| C3 | Other outcomes | DOI | cohort | 0 not found, 0 stopped, 0 skipped, 0 over the part cap, 0 excluded by the tracked cap | 33 | `meta.json` `accounting` |
| C4 | Kept records from accepted DBLP works | DOI | C1 | 28 | 28 | orchestrator join: every kept DOI is the DOI of one D10 work; 24 in S1, 4 in S2 |
| C5 | **J02 against the independent expectations, R=1** | output line multiset and counters | all 28 kept records | **0 differences** | 28 records | `gates/c5-3/compare-expected.out.txt` (`problems=0`, exit 0) against `crossref-demo.expected.json` (`ffab569c…83c7`); command in `gates/c5-3/driver-c5-3.sh` |
| C6 | **Same, R=2** | as C5 | as C5 | **0 differences** | 28 | same command, the `crossref-r2` run directory |
| C7 | Rerun byte equality, R=1 | output parts | crossref-r1 against crossref-r1-again | 0 problems | — | `gates/c5-3/compare-rerun.out.txt` |
| C8 | J02 accepted | record | C1 | 28 | 28 | `crossref-r1` `run-outcome.json` `ScholarChainIngest.ACCEPTED` = `INPUT` = 28 |

The C5 and C6 comparator outputs print `problems=0` but do not echo the run directories (review 2, INFO 2). The invocation is recorded in `driver-c5-3.sh`.

### 3.3 Matched and enriched DBLP works: measurable now, and what needs the downstream join

**Join key:** the normalized DOI.
- **DBLP side:** J01 `work-v1.doi`, lowercased from the `<ee>` URL.
- **Crossref side:** J02 `work-v1.doi`, which equals the `source-identifier-assertion-v1` `namespace=doi` `normalizedValue`. The Crossref `workId` is `crossref:<doi>`.
- **Pairing:** a DBLP `workId` and a Crossref `workId` pair when the normalized DOIs are equal.
- **Why this is not done now:** the downstream identifier jobs (J03/J04) refuse CROSSREF runs today (T-R1 to T-R8). The join is later downstream work, and no join result exists.

**Measurable now** (per-source counts over the 28 matched works; orchestrator counts unless a counter is named):

| # | Figure | DBLP side (28 works) | Crossref side (28 works) | Source |
|---|---|---|---|---|
| M1 | Works with a year | 28 | 27 (`YEAR_POPULATED`; `YEAR_ABSENT` 1) | DBLP: `dblp-types-raw.expected.json` records and `real-r1` works; Crossref: `crossref-r1` counters |
| M2 | Works with a venue | 18 | 22 (`VENUE_POPULATED`; `VENUE_ABSENT` 6) | as M1 |
| M3 | Works with at least 1 author mention | 16 | 16 (28 − `AUTHORLESS_WORKS` 12) | as M1 |
| M4 | Author mentions | 47 (35 in S1, 12 in S2) | 47 (`MENTIONS`) | as M1 |
| M5 | Mentions with an ORCID | 13 (`sourceAuthorIds`, all in S1) | 2 (`ASSERTIONS_ORCID`) | as M1 |
| M6 | Crossref-only fields | — | 14 published venues; ISSN and ISBN counted losses (`ISSN_NOT_STORED` 16, `ISBN_NOT_STORED` 38; H-G1); `YEAR_CONFLICT_PUBLISHED_ONLINE` 4; `CONTAINER_TITLE_EXTRA_MEMBER` 5 | `crossref-r1` `field-tallies` and `venues` |

The equal totals in M3 and M4 do **not** show per-work agreement. Agreement needs the join.

**Open: needs the downstream join.** Count each over the distinct DBLP `workId`s that have a DOI-equal Crossref `workId`. A field value of a pair is:
- **new:** Crossref has a value and DBLP has none;
- **repeated:** both have values that are equal after the field's normalization (year as an integer, normalized title, venue ID, ORCID as normalized `normalizedValue`);
- **conflicting:** both have values, and they differ after normalization.

| # | Count (per field: year, title, venue, ORCID per author position, record type) | Status |
|---|---|---|
| J1 | Distinct DBLP `workId`s with a DOI-equal Crossref work | open; expected to be at most 28 by construction (C4) |
| J2 | Distinct `workId`s with at least one **new** value, per field and in total | open |
| J3 | Distinct `workId`s with at least one **repeated** value, per field | open |
| J4 | Distinct `workId`s with at least one **conflicting** value, per field | open |
| J5 | DOI join conflicts (one DOI to more than one DBLP `workId`) | open; 0 duplicates in the inputs (D12), not a join result |

## 4. Carried into the experiment plan

`experiments/**` is owned by experiment-engineer. These items are inputs for its plan, not a written plan.

**Actual counts** (local runs only; no EMR; not representative):

| Run | Works | Author mentions | Coauthor pair candidates | Source |
|---|---|---|---|---|
| S2 real sample, J01 to J08 | 10 | 25 | 38 | `real-r1` `run-outcome.json`, `CoauthorPairExpansionJob/output/pairs` |
| S1 raw subset, J01 to J08 | 32 | 43 | 239 | `dblp-types-raw.expected.json` `J08.pairCount`, `MENTIONS` |
| Crossref J02, 28 records | 28 | 47 | — (J02 has no pairs) | `crossref-r1` counters |
| k=2000 re-cut (4F), J01 to J08 | 12,027 | 21,387 | 32,287 | `phase-4f/46-step5-runs-and-preservation.md` |

**What these counts are not:**
- **Authors** are author **mentions**. No researcher identity is resolved (`researcherId` null; entity resolution is phase 5).
- **Coauthor edges** are mention-pair **candidates** (`coauthor-pair-candidate-v1`). The temporal weighted coauthorship graph (Spark, phase 6) has not been built, so **no coauthor-edge count exists yet**.

**Multi-size performance** (4F, local single JVM, REAL_RAW_EXTRACT, R=1):

| Records | Duration | Wall | Peak work directory |
|---|---|---|---|
| 3,027 | 5.45 s | 6.41 s | 17.23 MiB |
| 6,027 | 9.73 s | 10.67 s | 35.24 MiB |
| 12,027 | 13.46 s (R=2 9.03 s) | 14.34 s | 73.1 MiB |

Sources: `phase-4f/45-calibration-and-k-decision.md` and `46`. The fit is a + b·k (`gates/calibration-fit.txt`). The calibration missed its frozen 25% band (`45`). No 4G performance run was made.

**Small-sample limitations:**
- 28 Crossref records, 42 DBLP works, and the first-in-stream k-cuts are not representative.
- The DEFENSIVE rules are tested on synthetic lines only.
- Timing on local WSL2 does not predict EMR.
- Two ORCID assertions are too few to support any identity claim.

**Recommended cloud cost controls for that stage.** Recommendations only. Nothing here is created, and each action stays under its owner and human gate:
- **Total AWS spend for the stage: below $25**, as a hard planning ceiling approved by the human.
- **Billing alerts:**
  - an AWS Budgets cost budget of $25 for the stage;
  - alerts at 50%, 80% and 100% of actual spend, plus a forecast alert at 100%;
  - a CloudWatch billing alarm as a backstop.
  - These are defined in Terraform by infra-engineer and applied only after human plan approval.
- **Cost monitoring:**
  - cost-allocation tags (`Project=ScholarChain`, `Stage`, `RunId`) on every resource;
  - a daily Cost Explorer check during the stage;
  - per-run cost recorded in the experiment's raw results.
- **Resource shutdown:**
  - transient EMR clusters with auto-termination and step-based termination;
  - no idle Neptune, ECS or OpenSearch capacity between runs;
  - teardown by an approved, source-controlled cleanup script after each run window.
  - Cleanup, destroy and scale changes need human approval (CLAUDE.md).
