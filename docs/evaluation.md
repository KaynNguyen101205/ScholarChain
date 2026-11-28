# Evaluation and evidence scope

**Update 2026-11-28.** The statements below that integrated AWS measurements are NOT AVAILABLE were written before the Ohio runs. What exists now:
step durations and counts of real single-node EMR runs (run 23: Hadoop chain about 7 minutes as 16 YARN applications, Spark graph about 2.5 minutes, R4 about 1 minute; 10K
and 50K Spark and R4 on EMR with R4 21/21 and 171/171, see `docs/agent-runs/phase-14/ohio-e2e-20261127/`). Still NOT AVAILABLE: retrieval and answer-quality
evaluation on a real system, elasticity (one fixed node), concurrency load results, and new held-out entity-resolution scores.


Local release candidate using retained aggregate evidence only. No scoring, protected-row read, grader invocation or new experiment was performed. Tests, data-integrity checks, match quality, system performance and course grading are separate measurements.

## Entity-resolution cohort and protocol

Nam Khanh Nguyen personally attests to labeling all 200 pairs and to independence of the intended 80 held-out pairs. This does not establish an all-actor access log. The original immutable evaluation covered all 200; its published label totals are 80 SAME, 78 DIFFERENT and 42 UNCERTAIN. Preserve that report and all UNCERTAIN labels.

A later prospective, pair-disjoint stratified split was generated and separately verified once. The aggregate receipt P5-ER-120-80-001-execution.json (external retained evidence, not bundled: ../../../outputs/P5-ER-120-80-001-execution.json), SHA `70619e9d15e4080fae6fbfb18b992a21f9e5f522024d266ae8c4335d4605b4ea`, reports selector/verifier exit 0, 200 unique parent pairs, verified parent hashes, intersection 0 and union equal to parent. P17 read only this aggregate receipt.

| Label | Parent | Calibration | Held-out |
|---|---:|---:|---:|
| SAME | 80 | 48 | 32 |
| DIFFERENT | 78 | 47 | 31 |
| UNCERTAIN | 42 | 25 | 17 |
| Total | 200 | 120 | 80 |

Pair-disjoint membership does not prove absence of historical tuning exposure. These pairs had a prior aggregate evaluation. Retained P5 audits found no applied label correction or tuning causation in their checked records, but did not establish complete later exposure history or current private-byte identity by those audits alone. The prospective split receipt establishes its stated parent checks; it does not rewrite those historical limitations.

**Measured held-out precision, recall, F1 and confusion matrix: NOT AVAILABLE.** No new scoring is authorized by this documentation. A later report must bind the frozen protocol, scorer/model/configuration and membership commitment, disclose prior evaluation, and state treatment of UNCERTAIN and abstentions. Do not silently use 80 as a binary-scoring denominator: 17 held-out labels are UNCERTAIN. Do not use held-out results for thresholds, prompts or model tuning.

## Retained engineering checks

| Evidence family | Observed result | Interpretation |
|---|---|---|
| r2 public sample | Historical local J01/J07/J08 smoke SUCCEEDED/COMMITTED; 10 teams, 38 pairs; CLI spec 11 passed | Small local execution and argument-contract coverage, not complete pipeline/scale. See [lineage](data-lineage.md). |
| P6 real offline correspondence | Record 277: b2 2347/2347, 4e 24/24; record 278: published part lists 2/2 per role/cohort | Scoped identity/completeness checks, not accuracy or semantic quality. |
| P6 J11 check | Record 301: 16 checks/cohort, 336/24 derived decisions, zero J10/J11 decisionId overlap | No activation or real J01/J02 upstream agreement; three b2 review items declared, not scored. |
| Graph baseline | b22: 280 edges, weight 281, R4 280/280; 4e2: 14 edges, weight 14, R4 14/14 | Local AQE-off graph/evidence results. See exact runs/windows in lineage. |
| Degree C1d | 17 focused and 315 service tests passed, scoped owner acceptance | In-process authority; fixed clock in M-2. No durable restart or official benchmark verdict. |
| P4 synthetic integration | R3c 69, decoder 26, assembly 41 passed in separate exit-0 runs | Injected synthetic tables; those runs did not cover full package/attachment validators. Later coverage must cite its own receipt. |
| P6 composer record 312 | Producer reports 89/89 synthetic tests and seven detected/restored deliberate breaks; independent APPROVE | Synthetic adapter/composer coverage, not real registration. Report SHA `7a5196acf475187801a5b2d0b4e8f5fe523e08c279e845c921bd6cb2c2d20549`. |

Do not sum these counts as unique tests across the project: compositions and repeated suites overlap. Official P16 B01/B2 remains separate from these local outcomes.

## Performance and AWS experiment gaps

The b31 local[2] measurement reported in P6 record 200 is 343 jobs, 1,006 completed stages, 2,734 tasks, shuffle write 11,724,198 bytes/read 11,783,766 bytes, median stage 31 ms and maximum task skew ratio 22.95. This is producer-attributed local measurement. It cannot fill missing executed-stage/shuffle measurements for b22/4e2, and is not EMR utilization or scalability evidence. Exact record-200 file hash is not supplied in this candidate.

The professor's personal scale approval, relayed from the owner's November 19 screenshot, calls for an initial small real integrated AWS run, then complete runs at approximately 10,000 and 50,000 real DBLP works. Record actual input sizes, elapsed times, resource allocation/utilization, gross cost and limitations. Report actual vector count separately, targeting up to 10,000 meaningful real vectors with justified shortfall. Bounded elasticity remains required; comparing fixed configurations is resource scaling, not automatic elasticity. Hold input and logic fixed for an EMR-configuration comparison.

**Those integrated AWS, two-scale, vector ingestion/retrieval and elasticity measurements are NOT AVAILABLE in this candidate.** The total $25 cap includes gross AWS consumption before credits and external API charges; remaining budget is not established here. No planning estimate is an actual bill or execution approval.

## Diagnostic graders and bonus evidence

The unchanged [release-input handoff](release-input-handoff.md) pins all three CSVs. V1 assessed no-history G; V2/V3 assessed r2 `987949fc7e7ef386b731359d0007ed3d64398bfe` using Claude Sonnet, with Phase 5 detected and Spark skipped in V2. Manual documentation corrections do not alter their verdicts or constitute a new grade. The owner reports emailing the CSVs to the TA; delivery is owner-reported, not independently verified here.

The emulator component report (external retained evidence, not bundled: ../../emulator-bonus/report.md) is a separate optional-bonus experiment, not AWS deployment evidence. Bonus award and course submission/access verification are separate from local test success.

## Reporting rule

Every future measurement needs a run/revision/input/configuration pin, command/exit receipt, units, denominator, exclusions and limitations. Missing metrics stay NOT AVAILABLE; no inferred score or fabricated zero. No private membership rows or benchmark answers belong in this file.

## Portable candidate scope

Historical hashes identify source artifacts, not this relocated successor. External evidence locators are provenance references, not bundled runnable inputs. See [candidate provenance](candidate-provenance.md) for current reporting deltas and pending release verification.
