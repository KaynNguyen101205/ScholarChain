# 4G: proposed work order (executable once the human authorizes; orchestrator)

**Status: PROPOSAL.**
- Stage 4G-A needs H-CR-1..8 (`04` §5).
- 4G-B and 4G-C each need a later human authorization.
- Build variants: shared core as `core` (Scala 3) and `core212` (Scala 2.12). hadoop and tests are Scala 3. contractTests runs against `core`.
- Every step follows the 4F conventions:
  - unique, hash-bracketed gate directories under `modules/hadoop/target/4g/`, using a 4G copy of `phase-4f/tools/gate-hash.sh`;
  - sbt only through `phase-4b1/tools/offline-sbt.sh`;
  - no staging, commit, push or cleanup;
  - failed gates are preserved;
  - reports are recorded under `docs/agent-runs/phase-04/phase-4g/`.

## 1. Stage 4G-A: bounded Crossref acquisition (dataset-engineer; orchestrator executes)

**A1. Write the capture tooling, with no network** (dataset-engineer):
- `datasets/sampling-policy/crossref-doi-cohort-v1.json`;
- `datasets/scripts/capture_crossref_cohort.py`. It is Crossref-only and reuses `api_pilot_transport.py` only if that file stays unchanged;
- `datasets/acquisition-orders/crossref-<date>.yaml` (ISSUED);
- the tests.

The policy encodes H-CR-2 to H-CR-4 exactly:
- the 33-DOI cohort, derived by the script from the tracked `dblp-raw` and `dblp-real` samples, and hash-bound;
- the select list;
- at most 33 GETs, 0 retries, concurrency 1, at least 5 s spacing, the per-body and total caps, the timeouts;
- stop on the first 429, 403 or 5xx, or on a forbidden key;
- create-exclusive outputs;
- no contact address unless H-CR-2 approves one.

A `--plan` mode makes no network call.

**A1 gate:**
- dataset suite exit 0;
- `validate_manifest.py` exit 3 with structural PASS, and the readiness section byte-equal to the `phase-4f/gates/s6-2` output (H-CR-6);
- the A1 hash bracket identical;
- a test proving the cohort is exactly the 33 DOIs, with SHA-256 recorded;
- a test proving the forbidden keys are refused.

**A2.** code-reviewer reviews A1, the H-CR-7 gate. APPROVE is required.

**A3. The single execution** (orchestrator, under H-CR-1):
- one invocation; the attempt marker makes it consumed;
- record the exit code, every request outcome, the bytes, and the first stop reason, if any;
- **no retry, whatever the outcome.**

**A4. Tracked results** (dataset-engineer):
- a minimized JSONL in parts of at most 64 KiB, within the total sample limit;
- a sidecar with per-field **presence counts**: ORCID, authenticated-orcid, ROR, ISSN, ISBN, multi-member title and container-title, organization `name` authors, missing `sequence`, non-ASCII names, the dates, funder, license, subject, reference;
- a `real_samples` entry;
- the `schemas/crossref.md` observed section;
- the LICENSES.md note.

Readiness flags are unchanged. The A4 gate is the same as A1.

**A5.** code-reviewer reviews A3 and A4. APPROVE is required.

**Stop at the 4G-A gate.** Report the presence counts to the human. **4G-B starts only on a human decision that the evidence suffices.**

## 2. Stage 4G-B: design freeze (consults; no implementation)

The consults are:
- domain, D-C1, D-C2, D-C3, D-C4 and D-C6, on the acquired sample, with vectors proposed;
- hadoop, the mapping table field by field, the counters and tallies, the bounds, the reject reasons, and the closed list;
- test, the T1 method;
- dataset, the field-presence facts.

The orchestrator consolidates them, and code-reviewer must APPROVE the frozen design. Fields never observed are rejected-or-counted by rule, and **no field is claimed** without observed evidence.

## 3. Stage 4G-C: implementation (after human authorization)

| Step | Owner | Deliverable | Gate |
|---|---|---|---|
| C1 | domain-engineer, test-engineer | Core `crossrefWorkId` and `crossref-author-name-v1` (A1/A2), additive, shared source, with module tests in both variants. Independent `crossref-source-vectors.independent.json` and its generator in `tests/contracts/**`, hash-recorded before comparison | `core/test` and `core212/test` pass at the 1461 baseline plus the new tests; a full `sbt check`; code-reviewer APPROVE |
| C2 | test-engineer | `tests/adversarial/hadoop/tools/expected_crossref_demo.py` and the expected files for the acquired sample, written from the frozen design only. **SHA-256 recorded before C3** | `--check` exit 0, same interpreter (`phase-4f/56` clarification 4) |
| C3 | hadoop-engineer | `CrossrefWorkAssembler` (`crossref-slice-v1`), source dispatch, the `ScholarChainCrossref` counters (at most 64) and tallies (at most 128), `openSource` accepting {OPENALEX, CROSSREF}. **The SOURCE_NORMALIZE downstream evidence-class set pinned** to {REAL_API_SAMPLE, SYNTHETIC}. Tests proving that identifier and candidate runs bound to a Crossref J02 run are REFUSED `UPSTREAM_REFUSED`. The re-targeted SourceFinalizationSpec and SourceGateSpec. The JOBS.md J02 Crossref subsection only | Focused `hadoop/testOnly scholarchain.hadoop.*` exit 0. A full check may fail only in the listed adversarial re-targets |
| C4 | test-engineer | The adversarial matrix of `02` C-T 2: a Crossref-source spec, the re-targeted SourceLineAdversarialSpec, a source-gate spec, a forbidden-key sentinel spec | s4-style focused and full gates exit 0 |
| C5 | orchestrator | Crossref J02 runs at R=1 and R=2 over the tracked acquired sample, REAL_API_SAMPLE. Preservation reruns. Field-presence report | See §4 |
| C6 | code-reviewer, orchestrator | The final integrated check (sbt check, dataset suite, validator), the final review, and an archive with a durable copy | APPROVE |

**Closed list (C3, proposed; frozen in 4G-B):**
- main: SourcePipeline, SourceNormalizeJob, a new CrossrefWorkAssembly, SourceCounters, PublicationGate (`openSource`), IdentifierPublication (the pin);
- tests: SourceFinalizationSpec, SourceGateSpec, and new specs;
- JOBS.md: the J02 sections only.

OpenAlexWorkAssembly is unchanged. J03-J06 code is unchanged.

## 4. Acceptance criteria (measurable)

1. **Acquisition (4G-A):**
   - exactly one execution, at most 33 GETs, 0 retries;
   - every outcome recorded;
   - the tracked sample within its caps;
   - per-field presence counts published;
   - readiness flags byte-unchanged;
   - two code-reviewer APPROVEs.
2. **Core (C1):**
   - the A1/A2 vectors match the independent vectors exactly;
   - both variants pass;
   - every existing golden and vector is byte-identical.
3. **Crossref J02 (C3-C5):**
   - INPUT = ACCEPTED + REJECTED, equal to the line count, with every reject counted;
   - **0 differences** against the C2 independent expected values, over the acquired sample, per output line and per counter;
   - R=1 and R=2 output multisets equal, with the run ID masked;
   - rerun byte identity on the same tree, C1-style;
   - the forbidden-key sentinel appears in no output byte;
   - counters at most 64 and tallies at most 128.
4. **Downstream unchanged:** identifier and candidate runs bound to a Crossref run are REFUSED `UPSTREAM_REFUSED`, and the SOURCE_NORMALIZE evidence-class set is pinned and tested.
5. **Preservation:**
   - the 4F P3 and demo runs (real, fixture, openalex, identifier, and the candidate demo) compared with the 4F comparator against fresh baselines taken at the 4G start;
   - **0 problems, with no label difference allowed**;
   - the OpenAlex J02 runs byte-identical.
6. **Claims:**
   - the closure statement names only fields observed in the acquired sample;
   - N2 for Crossref is reported as **implemented on a bounded, non-representative sample**, not as coverage;
   - ORCID, J03-J06 integration, and every row of `03` stay open.
7. **Final checks:**
   - `sbt check` exit 0, with all projects passing;
   - the dataset suite passes;
   - the validator gives exit 3 with structural PASS, and readiness byte-equal to the pre-slice baseline;
   - code-reviewer APPROVE.

## 5. Bounded validation inputs

| Input | Label | Use |
|---|---|---|
| The tracked acquired sample | REAL_API_SAMPLE | The only real evidence |
| The existing single record | REAL_API_SAMPLE | Kept as is |
| Spec-built lines | SYNTHETIC | The adversarial matrix only |
| `crossref-works.synthetic.jsonl` | SYNTHETIC | A must-reject input only |

**No `datasets/cache` read** outside 4G-A A3 and A4 (the capture itself), by dataset-engineer and the orchestrator under H-CR-1.

## 6. Independent expected values

- **C1 vectors and C2 expected values** are written from frozen text and the tracked sample only, never from production code. Their hashes are recorded before the code they check exists or is compared.
- **Interpreter version:** generators that embed the interpreter version are compared under the same interpreter only (`phase-4f/56` §2.4).

## 7. Preservation checks

- **Fresh baselines** at the 4G start: `regression-runs.sh` and `candidate-demo.sh` copied into 4G tools, with the base hash pinned.
- **The P3 comparison** uses `compare-regression-runs-v2.py`, with the fixture rule off and no allowed new counters.
- **The pins:**
  - `expected_openalex_demo.py --check`, `identifier-demo` and the candidate expectations unchanged;
  - the 4F `dblp-types-*` expected files unchanged.

## 8. Fallback if H-CR-1 is not granted

**4G' = R7 and R8 groundwork:** REAL_RAW_EXTRACT downstream widening, then a bounded identifier and candidate run over the raw extract. It needs:
- a human decision reversing `phase-4f/56` §3;
- a decision on the evidence-class mapping.

It needs no network. **It is not planned in detail here.**
