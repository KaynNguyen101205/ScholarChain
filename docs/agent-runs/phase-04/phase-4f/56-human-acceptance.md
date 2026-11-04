# Phase 4F: human scoped acceptance, clarifications, and outstanding-items reconciliation

## 1. Acceptance (human order 5, received 2026-11-04, verbatim)

> I accept the completed Phase 4F scope represented by archive
> SHA-256 235f255af64010b38f6004a854f89937a3e9996a021c22e2aea9305b9467f654.
>
> Record this as my scoped acceptance. Preserve existing source and
> historical evidence. Add these clarifications in the new acceptance
> record:
>
> 1. Reducer determinism compares output-line multisets with run IDs
>    masked. Initial-versus-final k-run comparison compares multisets
>    without masking. Neither establishes per-file byte identity.
> 2. "Committed tests" means review-package test source awaiting commit
>    at this checkpoint.
> 3. Phase 4 and all previously outstanding requirements remain open
>    unless explicitly closed by an accepted decision. Reconcile the
>    outstanding list against earlier handoffs and the pinned assignment.
> 4. The expected-value generator embeds the Python patch version.
>    Regeneration under Python 3.12.14 differed from 3.12.3 only in that
>    metadata string; do not describe it as a byte-identical regeneration.
>
> Retain the scoped G1 limits and all carried risks. REAL_RAW_EXTRACT
> remains unavailable to downstream identifier and candidate runs.
>
> Verify no drift, then prepare the commit proposal, literal allowlist,
> SHA-256 inventory, exclusions and exact whitespace findings. Include
> all authorized 4F planning, implementation and evidence. Do not add
> ChatGPT attribution or an external-review section.
>
> Do not rerun expensive gates if nothing has drifted. Stop before
> staging, commit, push or cleanup.

**What is accepted:** the Phase 4F scope in the review archive `ScholarChain-phase4f-review-20261104T225502Z-0bd448ce.tar.gz`, SHA-256 `235f255a…f654` (receipt `55`; durable copy in `/home/namkhanh/scholarchain-review-archives/`). This acceptance is scoped. It closes nothing outside that scope, and nothing that §4 lists as open. The existing source and historical evidence are preserved. **No earlier record was edited for this acceptance.** Where an earlier record's wording differs from the clarifications in §2, this record takes precedence.

## 2. Clarifications (they take precedence over the wording of the earlier 4F records)

1. **Determinism and identity claims.**
   - **Reducer determinism** (R=1 against R=2): the k-runs (`45`, `46`, `52`) and C3 compare **output-line multisets with the run IDs masked** (`tools/k-run-report.py`, `multiset`).
   - **Initial against final k=2000** (`52`, `53`; `tools/compare-krun-outputs.py`): compares output-line multisets per (job, named output), **without masking**, because the run IDs are identical by construction.
   - **Neither establishes per-file byte identity.** Wording such as "outputs identical" in `52`, `53` and `54` means multiset equality in this sense.
   - The P3 comparator's "byte-identical runs" (openalex, source) are a separate, per-file byte comparison (`46`). They are not affected by this clarification.
2. **"Committed tests"** in `22` §9 and `47` (the G1 evidence base) means **the review-package test source awaiting commit at this checkpoint**: DblpTypeCoverageAdversarialSpec, DblpTypeRulesSpec and DblpRawExtractEvidenceSpec, as archived. These tests are not yet in a git commit.
3. **Phase 4 and every previously outstanding requirement stay open** unless an accepted decision explicitly closes them. The reconciliation is in §4.
4. **The generator embeds the Python version.**
   - `tests/adversarial/hadoop/tools/expected_dblp_types.py:691` writes `sys.version` and the unicodedata version into the code-point table note of `dblp-types-raw.expected.json` and `dblp-types-adversarial.expected.json` ("computed with Python 3.12.3, unicodedata 15.0.0").
   - The "second regeneration byte-identical, 5 of 5" in `35`, and the "byte-identical" T1 files in `47`, held **under the same interpreter, Python 3.12.3**, only.
   - The human reports that regeneration under Python 3.12.14 differed from 3.12.3 **only in that metadata string**. That run was observed by the human, not by the orchestrator.
   - So **no regeneration is described as byte-identical across interpreter versions**. The expected values themselves are not affected.

## 3. Retained limits

- **G1** is scoped as in `47`, as corrected after `50`:
  - `rel` and `multiline_title` are open;
  - the other shapes are closed only for the 40 tracked raw records, in the review-package tests (clarification 2);
  - `editor`, `crossref`, `ee type` and `cdate` are counted, not mapped, and `cdate` rests on one record;
  - the evidence is first-in-stream-order and not representative;
  - the k=2000 run is not closure evidence.
- **REAL_RAW_EXTRACT** stays unavailable to downstream identifier and candidate runs. The DBLP downstream set is pinned to {REAL_RESERIALIZED, SYNTHETIC}, and such runs are refused.
- **Every carried risk** in `54` is retained, together with `53` INFO 2.

## 4. Outstanding-items reconciliation

**Sources:**
- the pinned assignment `~/cs441-reference/course-project` at `a139f4a5bbd1a4b434bc017454526fd2482836a4` (clean; README Phase 4, lines 1107-1199), with the required scope it cites;
- `next-slice-4f/01` §2 and §6, which reconcile `phase-4b2/21`, `phase-4c/28`, `phase-4d/27` and `30`, and `phase-4e/36` and `39`;
- `54`.

**Every row is OPEN unless it names the accepted decision that closes it.**

### 4.1 Assignment Phase 4 jobs

| Assignment item | State after 4F | Status |
|---|---|---|
| Job 1: DBLP record extraction, "support the selected DBLP record types present in the chosen snapshot" (N1) | J01 accepts the seven publication types under H2 (`15`, accepted). `www`, `person` and `data` are rejected and counted. Evidence: the 40 raw records in review-package tests, and the k=2000 prefix run | **Delivered within the accepted 4F scope.** The Phase 4 item stays open until the Phase 4 gate: the integrated scale run and the final Phase 4 review |
| Job 2: one normalizer per selected dataset; at least three additional datasets (N2) | Only OpenAlex (4C B3). Crossref needs an acquisition order. ORCID needs DEC-3 and G2. The third dataset is undecided | **OPEN** |
| Job 2: preserve abstracts and venues when available (N3) | Abstracts counted but not stored. OpenAlex `primary_location` not processed | **OPEN** |
| Job 3: arXiv and Semantic Scholar identifiers (N4) | No source | **OPEN** |
| Job 4: venue and affiliation blocking inputs (N5, G-4E-1) | No cross-source value | **OPEN** |
| Job 5: candidate features | Delivered in the accepted 4E scope | No change in 4F |
| Job 6: teams and pairs | Delivered in 4B2, extended to the H2 types in 4F | No change to status |
| Job 7: graph export preparation, J09 (N6) | Not implemented. Now unblocked by N1 | **OPEN** |
| Operational: the bounded EMR smoke-run script (N7, infra) | Not implemented | **OPEN** |
| Report items: maximum team size, largest pair expansion, largest blocking group (E2) | **Partially evidenced:** k=2000 prefix maximum team size 37, largest expansion 666, non-representative. The largest blocking group has only the 4E demo values | **OPEN** for representative values |
| Required scope: an integrated run of at least 100,000 DBLP works (README 461) | Not run. The largest run is 12,027 records | **OPEN** |
| Gate: a final Phase 4 code-reviewer APPROVE across all jobs | Not done. The 4F approvals cover 4F only | **OPEN** |

### 4.2 Evidence limits carried from earlier handoffs

| Item | State | Status |
|---|---|---|
| G1 (E1) | Scoped as in §3 | **OPEN** for `rel`, `multiline_title`, unlisted shapes and representativeness |
| G2 (ORCID record and works shape) | Unchanged | **OPEN** |
| E3: J02-J06 on real data | 5 OpenAlex records. Candidate oversize and the cap only on synthetic data | **OPEN** |
| E4: determinism | C1 byte identity on synthetic input. C3 and the k-runs as multisets (clarification 1) | **OPEN** as a limit |
| Acquisition readiness | All four sources BLOCKED (validator exit 3) | **OPEN** |
| Stale route-prerequisite text | Unchanged, as ordered | **OPEN** (needs a dataset order) |

### 4.3 Carried defects and documentation items

| Item | Owner | Status |
|---|---|---|
| F7 (foreign completion) and F8 (JOBS.md peak wording) | hadoop-engineer | **Closed by the accepted 4F scope** (`36`, `42`, `50`, `53`) |
| R1 and R3 (4B2) | hadoop-engineer, test-engineer | **OPEN** |
| L3 (4D): `openIdentifier` does not re-derive the evidence class | hadoop-engineer | **OPEN** |
| RR-4E-1: candidate IDs not re-resolved at rest | hadoop-engineer | **OPEN** |
| The whole-run Unicode LOW for the 4E expectation files | test-engineer | **OPEN**. 4F did not regenerate those files. The new 4F files carry their own table |
| The BK §2 wording LOW | entity-resolution-engineer | **OPEN** |
| G11, RR1-RR18, F2 (by design) | — | Documented, unchanged |
| 4C L1 and L3, F5, the `.gitignore` `__pycache__` rule, the five interpreted catalog counters, the non-null-total core helpers | various | **OPEN** |
| New in 4F (`54`): version-related pair duplication in `data`; dblpnote zero-author articles; journal on non-article types; the shared booktitle namespace; core212 coverage by the shared spec; Q11; refusal detail texts not asserted; A-3 candidate mixed label at module level only; the `evidenceProblem` branches untested (`53` INFO 2); OQ-T1-2 post-hoc | various | **OPEN**, carried |
| Process: the scratchpad instruction conflicts with the guard | factory-engineer | **OPEN**, carried separately |

## 5. Drift verification for this acceptance (observed; no expensive gate rerun)

Output in `gates/accept-drift/`.

| Check | Result |
|---|---|
| HEAD | `0bd448ce672f10fbc9d10fda92fd6f8ec089eac8`; index empty (0 staged) |
| `sha256sum -c raw-4f-delta.sha256` | 86 of 86 OK |
| Gate path-set snapshot | 483 paths, **byte-identical to `gates/s6-2/hashes/s6-2.post.sha256`**, so the final-check tree has not drifted |
| Archive against live | SHA-256 `235f255a…f654` recomputed. **2,189 of 2,189** archived repository files equal the live files |

Because nothing drifted, no gate was rerun, as the order allows.
