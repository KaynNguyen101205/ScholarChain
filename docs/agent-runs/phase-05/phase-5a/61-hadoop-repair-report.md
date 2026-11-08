# Record 61: hadoop-engineer repair report 5A-HE-2 (records 58 F1–F2, 56 NITs 5–7)

Stored by the orchestrator. Order `59`. hadoop (Scala 3) against core (Scala 3) only; no `modules/core` edit; JDK 17.

**Repair-only diff:** `61-hadoop-repair.diff` (copied from the owner's scratchpad; sha256 `0fe8c01d3a63cec63431ef33d64300175733f192e20a0130e4c21109c2617943`, orchestrator-verified; 10 files).

## Changes (owner's report, summarised)

- **F1 (MEDIUM), CandidatePublication.scala:** new `requireLabels`; failures refuse via `merged` → COMPLETION_MISMATCH. `openCandidateInRun` parses the run label once and passes completion and label to `mergeLevel`, completion to `mergeCap`. `mergeLevel` checks every block and coverage line (membership and no-block tail) carries the completion's `blockingPolicyVersion`, every `block-input` family passes `label.has`, every `block-input` side passes `CandidateTask.labelProblem(side, label)`. `mergeCap` checks every MatchCandidate and CandidateOverflow carries both completion labels. Links have no label field (R-14, documented). JOBS.md:1390 rewritten to match the code exactly (each side reader and its INTEGRITY reason; each family resolution and its reason); new paragraph JOBS.md:1392 on in-run label checks.
- **F2 (LOW), CandidateBlockingV2SeamSpec:** five seam cases — AssociationSubjectMapper in a v1 run → UNSUPPORTED_UPSTREAM_POLICY; `loadVenues` venue of another run → UPSTREAM_SOURCE_MISMATCH; venue under `openalex-slice-v1` → UNSUPPORTED_UPSTREAM_POLICY; two `normalizedName` for one `venueId` end to end → VENUE_JOIN_FAILED; `OrphanRecordAssociationMapper` (W99, no work line) → ASSOCIATION_NOT_IN_RECORD.
- **NIT 5:** outcome `featureSetVersion` is null when no label was bound. **NIT 6:** `CandidateLabel.parse` uses `openAlexPinOf`: v1 → `openalex-slice-v1` explicitly; any other label uses its binding's `openalex-slice`, refused if absent. **NIT 7:** comment-only fixes OpenAlexWorkAssembly.scala:127-130, IdentifierObservations.scala:82-84; `r.jobs.isEmpty` added to the pin-spec case.
- **New test file:** `CandidateInRunLabelSpec.scala` (15 tests). Modified: JOBS.md, CandidatePublication, CandidateLabels, CandidatePipeline, OpenAlexWorkAssembly (comment), IdentifierObservations (comment), CandidateBlockingV2SeamSpec, CandidateBlockingV2Spec (+2), CandidateOpenAlexPinSpec.

## Owner's evidence

- Focused: 48/48 on the four specs. **Mutation check:** with every new rule disabled, 18 failed and 8 passed as predicted (13 in-run cases fail "the in-run check accepted a record of another label"; both controls pass; seam cases fall back to their predicted reasons); files restored (`sha256sum -c` OK).
- **Gate:** `hadoop/scalafmtCheckAll` success; `hadoop/test` 2026 run, 165 suites, **2026 succeeded, 0 failed** (2004 + 22). Log `gate2.out` (`cc3f6082…b447`).
- **H5(a) replay into `target/5a/he2/`** (RunId `run-4e…d0a`, `--blocking-policy blocking-key-v1`, same upstreams and config, classpath identical to he1): SUCCEEDED; 35 of 38 files identical, the 3 run-level files differ as expected. **Orchestrator re-check: 35 identical; differing: `candidate-run-completion.json`, `run-manifest.json`, `run-outcome.json`.** v2 chain not rerun (the repair changes only read-only gate checks; v1/v2 pin values unchanged).
- Counters/catalogs unchanged (v1 46/16, v2 54/22); reject format unchanged.

**Risks (owner):** CandidateBlockLink has no label field, so link labels are not checked in-run (R-14, documented; not ordered). he1's v2 run not re-verified against the stronger in-run check on real data (outputs unchanged; synthetic v2 control passes). DRAFT policies; uncommitted tree.

NEXT: code-reviewer re-review of the repair diff (5A-CR-4b); orchestrator integrated `sbt check` (gate-2, running).
