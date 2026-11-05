# 4H H5 work order: adversarial comparison, re-targets and `sbt check` (test-engineer)

**Authority:** `phase-4h/00` (H-8; "Investigate any disagreement against the rules and inputs").

**Build variant:** `tests/**` is Scala 3. `contractTests` and the adversarial project run against `core` (Scala 3). Shared `modules/core` builds as `core` and `core212` (Scala 2.12) and is byte-unchanged. `sbt check` exercises both.

**Inputs:**
- The implementation (H3/H4, gate `target/4h/h3-2`): `LocalEnrichmentReport` and `EnrichmentPolicy` on the hadoop test classpath; `LocalIdentifierRunner --source-type`.
- **Your recorded H2 deliverables** (`phase-4h/05`). They are frozen: **do not edit the generator, the expected file, the vectors or the contracts files**. Any change needs an orchestrator ruling that keeps both hashes.

## Deliverables (`tests/**` only)

1. **A new adversarial spec, for example `CrossrefEnrichmentAdversarialSpec`.** It runs inside `sbt check`.
   - **Pin first:** the SHA-256 of the expected file and of the vectors file.
   - **Build from tracked inputs, in a fresh temporary root,** using the `07` F1 labels:
     - the S2 J01/J07/J08 run;
     - the S1 raw J01/J07/J08 run;
     - the Crossref J02 run;
     - IR-S2 and IR-S1 with source type CROSSREF;
     - then the report.
   - **Compare with the expected file:**
     - per identifier run, the J03 observations and counters, J04 groups, conflicts and counters, and the evidence classes. Apply RunId placeholders, and ORCIDs as SHA-256 per your conventions;
     - the measurement section, in full.
   - **Run every vector** of the vectors file against `EnrichmentPolicy`, through policy-level projections where J04 cannot produce the case (V-02), and compare the classes and refusals.
   - **Determinism:** R=1 against R=2 (reducers 1 and 2) gives an equal measurement.
   - Label it OBSERVED where it runs on tracked real inputs, and DEFENSIVE for synthetic vectors.
2. **`LabelPrescanAdversarialSpec.scala:318-335`:**
   - re-target the raw-identifier refusal to the H-2 behaviour (SUCCEEDED, with the upstream class REAL_RAW_EXTRACT recorded and the derived class REAL_SAMPLE_DERIVED), **without weakening it**;
   - add an explicit candidate pin (`CandidateUpstreams.evidenceClasses(CandidateRole.DblpExtract)` = {REAL_RESERIALIZED, SYNTHETIC});
   - keep the candidate RAW refusal tests (:337-364) byte-unchanged;
   - keep :306-316 unchanged.
3. **Candidate refusal, before any write:** cover any case that the module specs do not already cover. Assert that no manifest or run directory exists.
4. **`HadoopTestWiringSpec`:** entries for every new spec.

## Disagreements

**If the implementation and your expectations disagree:**
- **Do not change either.**
- Investigate against the policy (`0ae20590…`) and the allowed inputs.
- Report each difference with the policy section that decides it and the owner who must repair.
- Return BLOCKED-ON for a production or policy defect, or ask the orchestrator for a ruling if the expectation was wrong.

## Gates (`D=modules/hadoop/target/4h/h5`, each bracketed by `gate-hash.sh $D <gate> pre|post`)

- **h5-focused:** `offline-sbt.sh "hadoop/testOnly scholarchain.adversarial.*"` (or the adversarial project's equivalent; state the exact command). Exit 0.
- **h5-check:** `offline-sbt.sh check`. Exit 0. This writes `.claude/.last-test-run` through `markTestRun`.

**Report:** every file with its SHA-256 and hunks, exact counts per project, and every difference with its investigation.

## Rules

- Write only `tests/**`.
- No `datasets/cache`.
- No network.
- No staging, commit or cleanup.
