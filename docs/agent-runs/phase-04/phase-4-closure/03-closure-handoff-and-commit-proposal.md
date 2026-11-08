# Phase 4 local closure: R15 review record, handoff and commit proposal (orchestrator; human order `00`)

**Status.**
- The closure work is complete and reviewed. **R15 (code-reviewer, work order 4C-R15): APPROVE.**
- **Verdict on local Phase 4 closure: YES, with no blocker.** One condition remains, and it is the human's to meet: record that the carried dispositions of rows 3, 5–11, 19, 20 and 24 are accepted Phase 4 residuals. That is the R15 ledger precondition and report §9.
- **State of the repository.** Nothing is staged, committed or pushed. HEAD is `b0b05c77b9fe483aa518c2c7000783260a370f1f`, and the index is empty.
- No acquisition, no cache traversal, no cloud work, no Terraform and no deletion took place.
- This record holds no raw iD and no DOI string.

## 1. Accepted baseline and pins

| Item | Value |
|---|---|
| Accepted report (human order `00`) | `docs/phase-04-hadoop-report.md` at `adf8b12e…`, preserved byte-for-byte as `reviewed-report-adf8b12e.md`. Pins are in `accepted-report-pins.sha256`, together with the report order `phase-4-report/00` (`2470a2b1…`) and the review handoff `phase-4-report/01` (`8e72a65f…`) |
| Updated report | `docs/phase-04-hadoop-report.md` at `59340144…`. Its "Changes since the accepted version" section lists each change |

## 2. Work orders and results

| Item | Owner | Result |
|---|---|---|
| R14 inventory | Explore (read-only) | Each item verified at HEAD; owners and offline feasibility recorded |
| No-shared-mutable-state regression check (item 1) | test-engineer, 4C-TE-1 | `NoSharedMutableStateAdversarialSpec`: a reflection walk over the hadoop main classes (975, 334 of them global objects) and the core main classes (735, 397 global objects). It has 15 negative controls, each flagged under its expected rule, and 3 clean controls. **It found 8 real shared static arrays**: `EntityRewriter` ×6 and `FramingScanner` ×2 |
| Shared arrays fixed | hadoop-engineer, 4C-HE-1 addendum | Replaced with `immutable.ArraySeq.ofByte` and `ofInt`, bytes unchanged; the check reports 0 findings. Not physically immutable: `unsafeArray` is reachable, though no code calls it, and that is within the check's stated exclusions |
| OpenAlex venue (item 2) | hadoop-engineer, 4C-HE-1 | Under `openalex-slice-v2`: `venueIdFromName(OPENALEX, …)`, with `externalIds [openalex:S…]` keeping the provider ID per A:1132. On the real sample: 5 venues populated, 2 venue lines. **Under v1** the output is byte-identical to the 4F baseline. **J03/J04** accept v1 and v2. **The candidate run is pinned to v1**: a v2 chain is refused with `UPSTREAM_SET_INCONSISTENT`. Widening the pin needs an entity-resolution-engineer review. No core change |
| Abstracts (item 2) | assessment (4C-HE-C1) | The retained inputs hold 0 abstracts. The boundary is kept: count only, under the Phase 3I scoped decision |
| arXiv and Semantic Scholar (item 2) | assessment (4C-HE-C1) | The authorized inputs hold 0 usable fields, so no acquisition is proposed. Row 3 stays an open instructor item (A:1137) and needs a human decision |
| J09 enrichment tables (item 3) | consults 4C-SE-C1, 4C-ER-C1, 4C-HE-C1 | **Dependency documented, nothing implemented.** The reasons: no Phase 6 consumer before Phase 5; attaching to DBLP works needs a new entity-resolution label; every option needs an unapproved `graph-export-manifest` expansion in both variants. See record `02` |
| R14 repairs (item 1) | hadoop-engineer (4C-HE-1), dataset-engineer (4C-DSE-13), build-engineer (4C-BE-1), entity-resolution-engineer (consult, record `01`) | Repaired: 4B2 R1, 4B2 R3, 4D L3, 4C L1, 4C L3, F5, the `CrossrefTextRepairSpec` wording, the review-rule wording, 4K N-1 and N-2, both manifest and schema notes, and `.gitignore`. Closed by recorded consult: BK §2 LOW. Carried: RR-4E-1, H-C (1)–(7), the breach-spec cause, the 4E Unicode LOW, the OpenAlex reject-excerpt hardening, E3 and E4 |
| Adversarial retargeting | test-engineer, 4C-TE-2 | All 105 failures caused by the label change were fixed. The v1 pin is applied wherever venue is not under test. A new v2 oracle `expected_openalex_venue_demo.py` was added. **Every frozen expectation is unchanged.** Deviation: the oracle is a new file, because editing the old one would have broken a pinned input of the frozen Crossref expectation |
| Report update (item 4) | documentation-engineer, 4C-DOC-1 and 4C-DOC-2 | Only changed results and dispositions were updated. The JOBS citations were re-verified after the JOBS.md edits. The update cites gate c3 |
| Row dispositions | orchestrator, record `02` | Rows 5–11, 19, 20 and 24, each with a milestone, owner, deliverable and exit evidence. Obligations stay OPEN. The 100,000-work target is kept, and the local single-JVM measurements are the baseline |

**Run-parameter decision (orchestrator, routine).**
- J02 takes `openAlexPolicy`, with v2 as the default and v1 available on request. Without it, the v1-pinned candidate run could never get an upstream.
- An explicit OpenAlex label on a non-OpenAlex run is refused. So is an empty runner value.

**G-1 incident (process).**
- dataset-engineer's wait loop matched the preflight's own pattern, which produced a false BUSY for about 25 minutes.
- The orchestrator's attempt to stop that process was denied by the permission classifier, and no workaround was used.
- The preflight was hardened to ignore waiter loops (`phase-4-closure/g1-preflight.sh`).
- No sbt run overlapped the dataset suite.

## 3. Gates

| Gate | Result |
|---|---|
| c1 (`gates/check-closure-c1/`) | Passed before the R15 repairs: hadoop 1974 |
| c2 (`gates/check-closure-c2/`) | **Stopped by the orchestrator** during the dataset suite so that C1 could be fixed. Its partial output is kept as evidence. Superseded |
| **c3, gate of record** (`gates/check-closure-c3/check.summary.txt`, `3ec68f7f…`; tree pin `gates/tree.closure-c3.sha256`) | `sbt check` exit 0, 0 FAILED: contractTests 912, core 1737, core212 1737, hadoop 1979, sparkAnalytics 97; 1 known canceled permission test. Dataset suite 1502 OK. Validator STRUCTURAL PASS: global exit 3 (source readiness), batch blocker CONSUMED. Cohort MATCH; `--plan` refuses; 6 of 6 oracles identical; Layer A, expected pins, fixtures 98/98, registered fixture and record 19 all OK; tree pre-check and post-check OK. The core and hadoop no-shared-state tests pass. The "not OK 1" lines count each check file's own appended `exit 0` line, not a failure |

## 4. R15 review record (code-reviewer, work order 4C-R15, with two confirmation passes)

**First pass:**
- **Closure delta: APPROVE.** Local closure: YES. Blockers: none.
- **Verified:**
  - v1 is byte-identical;
  - the J03 label is read from the J02 manifest and checked per line;
  - the candidate pin holds in three places;
  - the candidate boundary and J09 are unchanged;
  - the R14 repairs do what they claim;
  - the no-shared-state check is not vacuous;
  - frozen evidence is unchanged;
  - about 110 JOBS citations in the report are correct.

**Findings and their disposition:**

| Finding | Severity | Owner | Disposition |
|---|---|---|---|
| F1: JOBS.md contradicted the v2 contract at `:887`, `:889`, `:425-426`, `:1034`, `:1171` and `:655-658` | LOW | hadoop-engineer (4C-HE-2) | **Fixed** in place; JOBS.md stays at 1577 lines |
| F2: stale counter totals at `:552` | LOW | hadoop-engineer | **Fixed**: 48/78 under v1, 49/79 under v2 |
| F3: the report did not cite the integrated gate | MEDIUM | documentation-engineer (4C-DOC-2) | **Fixed**: c3 cited, and rows 13, 15, 23, §2.1 and §9 updated |
| F4: record `02` cited a stale JOBS line | LOW | orchestrator | **Fixed**: now `JOBS:955`, which was `:943` at `b0b05c77` |
| F5: the R1 fix failed open when the pre-commit existence check threw | LOW | hadoop-engineer | **Fixed**: the commit is refused; seam `targetExists`; fault test and negative control |
| F6: an explicit v2 label on a non-OpenAlex run was accepted | LOW | hadoop-engineer | **Fixed**: refused |
| F7: the arrays are not physically immutable | INFO | documentation-engineer | **Fixed** in §2.1 |
| F8: the c1 script header was stale | INFO | orchestrator | **Fixed** in the c2 and c3 scripts; c1 stays as it ran |
| F9: row 3 has no milestone | INFO | human | **Carried** as obligation 10 |
| F10: v2 venues are keyed by folded name | INFO | entity-resolution-engineer | **Carried** to the pin-widening review |

**Confirmation pass 1: REQUEST_CHANGES, for C1 only.**
- F1, F2 and F5 closed.
- F6 closed except for **C1**, which was LOW: an empty `--openalex-policy` value bypassed the refusal.
- C1 was fixed by hadoop-engineer (4C-HE-3): the runner now refuses an empty or blank value, with a test.
- Gate c2 was stopped, and c3 was run.

**Confirmation pass 2:**
- C1 closed, and no new defect was introduced.
- **APPROVE, conditional on c3. c3 met every condition.**
- Local closure: **YES, no blocker.**

## 5. Obligations still due for the final project (instructor and Course HQ; all OPEN)

| # | Obligation | Source | Milestone | Owner | Exit evidence |
|---|---|---|---|---|---|
| 1 | J09 researcher-level export over match decisions | A:1158, A:2240 | Phase 5, then 6 | hadoop-engineer, domain-engineer (both variants), spark-engineer, after entity-resolution-engineer | J09 outputs with `matchDecisions`; reader specs; APPROVE |
| 2 | J09 topic, institution and other enrichment files | A:1158 (consumer A:1268) | Phase 5 or 6, or earlier by human decision | human scope; entity-resolution-engineer label; domain-engineer manifest expansion; hadoop-engineer; spark-engineer | Contract tests in both variants; J09 run with the tables; reader spec |
| 3 | Venue and affiliation blocking | A:1141 | Phase 5 | entity-resolution-engineer, domain-engineer, hadoop-engineer | `blocking-key-v2` with vectors; J05 under v2 |
| 4 | Actual distinct-author counts | HQ-2 | Phase 5 report | entity-resolution-engineer, hadoop-engineer, spark-engineer | Researcher-count table from accepted resolution |
| 5 | Distributed performance at several sizes | HQ-2 | Phase 15, Experiments A and B | experiment-engineer, infra-engineer, deploy-engineer | Manifests and immutable raw EMR results at 3 or more sizes against the local baseline; human cost approval |
| 6 | EMR smoke script; S3 input and output prefixes | A:1169, A:2207, A:1186 | Author in Phases 12–13; run in 14 | infra-engineer, hadoop-engineer, deploy-engineer | Reviewed plan; approved apply; smoke report; prefixes set |
| 7 | 100,000-work integrated run (target kept) | A:459-461 (A:467) | Before Phase 15 | hadoop-engineer (R-4J-A-1), spark-engineer (F-6), human | Run with 100,000 works or more, with counts |
| 8 | Representative maximum team, pair expansion and blocking group | A:1155, A:1172 | With 7 | hadoop-engineer | Counters of the run in 7 |
| 9 | Parser real-shape residue | A:2243 | With 7 | dataset-engineer, hadoop-engineer | A tracked raw record per shape and a J01 spec, or human acceptance |
| 10 | arXiv and Semantic Scholar identifiers | A:1137, A:2222 | **Needs a human decision** | human, then dataset-engineer, domain-engineer, hadoop-engineer | Namespace plus real sample, or recorded instructor acceptance (A:451) |
| 11 | Abstracts when available or permitted | A:1133, A:2305 | On any future acquisition | human, hadoop-engineer, domain-engineer | Permitted abstract reference with provenance, or the disposition in the final report |
| 12 | Coverage on larger samples (OpenAlex; ORCID G2-R) | HQ-1, R13 | Before Phase 16 | dataset-engineer, human orders | EXECUTED batches; coverage recomputed |
| 13 | 1,000,000-edge scale, subject to budget | A:462 (HQ-2 allows fewer) | Phase 15 | experiment-engineer | Raw results, or a documented limit |
| 14 | AWS under $25, billing alerts, cost monitoring, shutdown | HQ-3 | Phase 12 onward | infra-engineer, human | Budget and alarm Terraform; cost record; cleanup evidence |
| 15 | Final per-source description and small-sample limits | HQ-1, HQ-2 | Phases 16–17 | documentation-engineer | Final report sections, based on report §5–§7 |

**Project items that also stay open:**
- the entity-resolution consult before any Phase 5 use of J04, J05 or J06 records;
- the entity-resolution review before the candidate OpenAlex pin widens;
- the carried R14 items;
- the restricted-copy dispositions.

## 6. The commit proposal (`gates/commit/`)

`make-proposal.py` generates the package. It writes:
- the allowlist;
- the new exclusions and their retention list;
- the whitespace findings;
- the proposal check;
- the inventory;
- the package pin.

The generator stages nothing. The figures are in §6.1, which the orchestrator fills from `proposal-check.txt` after the final run.

### 6.1 Figures (from `gates/commit/proposal-check.txt`)

**Reconciliation with `git status`.** It showed 810 entries: 49 ` M` and 761 `??`. This was the final generator run, with all nine package files present.

| Group | Count | Disposition |
|---|---|---|
| Prior exclusions | 661 | All present and untouched. **Excluded.** They are 626 + 18 (`phase-4j/gates/pre/excluded-626.txt`, `phase-4j/gates/4j-accept/new-exclusions.txt`) and 17 (`phase-4k/gates/4k-commit/new-exclusions.txt`) |
| New exclusions | 2 | **Excluded**: the raw sbt logs `gates/check-closure-c1/check.out.txt` and `gates/check-closure-c3/check.out.txt`, each over 1 MiB, following the 4J and 4K precedent. Their sha256 and size are in `gates/commit/excluded-retention.txt`. Each summary is committed |
| Modified tracked files | 49 | **Proposed** |
| New technical files | 9 | **Proposed** |
| Integrated report | 1 | **Proposed** |
| Report order and review records (`phase-4-report/00`, `01`) | 2 | **Proposed** |
| Closure records and gates | 71 | **Proposed** |
| 4K post-commit files | 6 | **Proposed**, assessed individually below |
| Package files | 9 | **Proposed** |

**Totals.**
- **Reconciliation:** 661 + 2 + 138 + 9 = 810 of 810.
- **Allowlist: 147 paths.** 49 modified, 98 added, 0 deleted.

**Superseded c1-era pin (review R-3).** `gates/delta-closure-code.sha256` pins the closure delta as it stood at gate c1, before the R15 repairs. Eight of its paths changed afterwards:
- `modules/hadoop/JOBS.md`;
- `PipelineDriver.scala`, `SourcePipeline.scala`;
- `DblpPostCommitWithdrawalSpec.scala`, `LocalSourceRunner.scala`, `OpenAlexVenueSpec.scala`, `SourceTestSupport.scala`;
- `docs/phase-04-hadoop-report.md`.

So `sha256sum -c` on that file reports those 8 as FAILED. It is kept as c1 evidence. The final hashes are in `gates/tree.closure-c3.sha256`, which covers the code tree, and `gates/commit/inventory.sha256`, which covers every committed path.

**The six 4K post-commit files**, assessed individually. Each passed the holder-iD screen (hyphenated, compact and percent-encoded forms, 0 matches) and has 0 new iD-shaped values.

| File | Contents | Why it is useful |
|---|---|---|
| `phase-4k/25-order-acceptance-and-commit.txt` | The human's verbatim 4K acceptance, ratification and commit order | It is the only record of the ratification |
| `phase-4k/gates/4k-commit-run/step1.txt`–`step4.txt` | The staging and commit verification for `b0b05c77`: reconciliation, blob hashes, holder screen, whitespace match, commit checks | Evidence of the commit |
| `phase-4k/gates/4k-commit-run/diff-cached-check.exit` | The exit code `2`, under the approved exception | Evidence of the whitespace check |

All six are Git-safe and add evidence, so all six are proposed.

**Content checks.**

| Check | Result |
|---|---|
| Disallowed, ignored or bytecode paths | 0 |
| Secret-shaped values | 0 |
| CR characters | 0 |
| Empty files | 0 |
| ORCID-shaped values | 23 distinct, all already in HEAD, 0 new |
| Holder iD outside the K-3c(a) fixture set | 0 |

**Whitespace.**
- The check was `git diff --check` for modified files and `--no-index --check` for new files, over the complete proposed set, package files included.
- **There are exactly 2 findings, both "trailing whitespace":** `gates/check-closure-c1/check.summary.txt:14` and `gates/check-closure-c3/check.summary.txt:14`. Each is the "dataset suite … OK " line that the gate script writes through `tr`. They are recorded in `gates/commit/whitespace-findings.txt`.
- **Exception requested:** commit these two bytes as they are. The summaries are hash-pinned gate evidence, and 4K used the same pattern.
- There are 0 findings in code, tests, records or the report.

**Commit message.** `gates/commit/commit-message.txt`.
