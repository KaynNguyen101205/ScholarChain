# 4H H2 work order: independent expected values (test-engineer, fresh instance)

**Authority:** human order `phase-4h/00` (H-8: "Give the fresh test-engineer the frozen rules and hash-bound input list without the consult estimates or planning counts. Record the independent generator and expected results before the implementation they test.")

**Build variant:** `tests/**` Scala sources are Scala 3. `contractTests` runs against `core` (Scala 3). Shared `modules/core` also builds as `core212` (Scala 2.12). `modules/core` and `modules/hadoop` must stay byte-unchanged in this stage. No 4H implementation exists yet.

## Goal

Compute, from tracked inputs only, the expected outputs of two Phase 4H identifier runs and of the measurement defined by the frozen policy.
- **IR-S2:** the S2 DBLP J01 run plus the Crossref J02 run.
- **IR-S1:** the S1 raw-subset DBLP J01 run plus the same Crossref J02 run.
- **The policy:** `modules/entity-resolution/policy/dblp-crossref-field-comparison-v1.md`, SHA-256 `0ae20590c60e9ede23252ff84f83315d276b1a0aa7f86e8ba900c09ee0fa0421`.

**What the implementation will do (for your understanding only; do not read it, it does not exist yet):**
- J03 and J04 will accept one CROSSREF source upstream with the policy `crossref-slice-v1`, paired to the source.
- The J03 and J04 rules themselves are unchanged from 4D, except for the source-paired policy check.
- `originPolicyVersion` on a Crossref-origin observation is `crossref-slice-v1`.
- `sourceType` is `CROSSREF`.
- Observation, group and conflict formulas are as in `expected_identifier_demo.py`.

## Allowed inputs (exhaustive; hash-bound, re-hashed on every run)

- **The `next-slice-4h/06-addendum-1.md` A-3 table.**
  - Every row, with the stated SHA-256.
  - Its `modules/hadoop/JOBS.md` row means the `cd53f45` blob, read with `git show`.
- **The policy above.**
- **`next-slice-4h/06-addendum-1.md` and `next-slice-4h/07-review-approve-and-final-package.md`.**
  - They hold structural figures that follow from the cohort definition.
- **This work order.**

**Forbidden:**
- `next-slice-4h/03` and `next-slice-4h/04`, including its planning-observation table;
- any other file under `modules/**` (the working-tree JOBS.md included);
- `experiments/**`;
- any run tree under `target/`;
- any 4H diff;
- the consult transcripts.

If you need a value that the allowed inputs do not determine, raise `Undetermined`. Do not guess, and report it as an open question.

## Deliverables (all under `tests/**`, which you own)

1. **`tests/adversarial/hadoop/tools/expected_crossref_enrichment.py`**
   - Standard library only.
   - Run as `python3 -I -B`. Never imported.
   - Modes: `--check` (verify the committed outputs) and the default (write them).
   - Fail-closed `Undetermined` on any path the inputs do not determine.
   - A hash-bound `ALLOWED_INPUTS` list.
   - Copy, do not import, the formulas you need from the allowed generators, as 4G did.
2. **`tests/adversarial/hadoop/src/test/resources/expected/crossref-enrichment.expected.json`**
   - Per identifier run, using the labels and RunId placeholders of `07` F1:
     - every J03 observation (ID, namespace, subject, path, origin source and policy, normalized value);
     - the J03 counters;
     - the J04 groups (ID and members) and conflicts;
     - the J04 counters;
     - the upstream evidence classes and the derived identifier evidence class.
   - Then the measurement per policy §7:
     - B and its four-part partition, per run and in union;
     - Q, J1 against Q, and J5 (DOIs and excluded workIds);
     - per field, every class count;
     - J2, J3 and J4 per field, plus the unions over F_total and the labelled variant with venue;
     - both profiles, each summing to J1;
     - the ORCID-group report;
     - a per-J1-work table of workId, crossref workId, DOI and the class per field.
   - **Content rule (H-7, policy §9):** identifiers, classes, numbers and non-text scalars (year, recordType, counts) only.
     - Titles appear only as the SHA-256 of the compared key.
     - ORCID values appear only as the SHA-256 of the normalized value, everywhere, including in J03 and J04 records.
     - No title, name or other Crossref text.
     - The hex encoding is lowercase SHA-256 hex. State the exact convention in the file.
3. **`tests/adversarial/hadoop/src/test/resources/expected/crossref-enrichment-vectors.independent.json`**
   - Hand-checkable synthetic vectors covering every class of every field.
   - The title fold, with exact and after-fold equality.
   - The `recordType` table, including an unlisted type.
   - Zero authors as absent.
   - ORCID-set multi-class membership.
   - J5 (a) to (e), including a cross-run case.
   - The refusals R-1 to R-8.
   - No double counting in the unions.
   - Both profiles.
   - Each vector states its expected result. Synthetic DOIs only, under `10.5555/`.
4. **A `tests/contracts` characterization:**
   - a new vector file plus a new spec;
   - it shows that core's exact-identifier observation contract already accepts a CROSSREF WORK `doi` observation (`crossref:<doi>`) and a CROSSREF MENTION `orcid` observation;
   - it must pass now, before implementation;
   - new files only; no existing vector or spec changes.

## Gates (in `D=modules/hadoop/target/4h/h2`, then copied by the orchestrator)

- `python3 -I -B …/expected_crossref_enrichment.py --check` exits 0.
- A second regeneration into a scratch path outside the repository is byte-identical.
- A negative `--check` on a copy with one value changed exits 1.
- `docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "contractTests/testOnly <your new spec>"` exits 0, wrapped with `docs/agent-runs/phase-04/phase-4f/tools/gate-hash.sh $D h2-contracts pre|post`.
- **Report:**
  - the SHA-256 of every file you create;
  - every self cross-check;
  - every interpretation you made and every open question.
  - **Do not run the implementation.** It does not exist.

## Rules

- No sbt beyond the contract gate.
- No `datasets/cache/**`.
- No network.
- No edits outside the four deliverables.
- No staging, commit or cleanup.
- End with the `docs/agents.md` report contract.
