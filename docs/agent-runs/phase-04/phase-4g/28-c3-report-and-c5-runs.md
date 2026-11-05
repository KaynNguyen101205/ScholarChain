# 4G-C3: hadoop-engineer report (summary), and the C5 runs and preservation (orchestrator, observed)

## C3 (order `25`)

**Status:** COMPLETE, within the closed list. The C1 API is consumed as it is. No core, core212, Spark or build change.

**New main file:** `CrossrefWorkAssembly.scala` (943 lines).

**Modified, within the allowed places:**
- `SourceNormalizeJob.scala`: the job key, `SourceDispatch`, `venues`, `of(source)`, and the Crossref W and V paths; `SourceOutputs.All` unchanged;
- `SourceCounters.scala`: the Crossref catalogs appended; OpenAlex unchanged;
- `SourcePipeline.scala`: :208-230, :396, :410, :419-466, :666;
- `PublicationGate.scala`: :649 and :665-666;
- `IdentifierPublication.scala`: :95-96, the pin;
- `SourceRejectRecord.scala`: scaladoc only;
- `JOBS.md`: :360, :362, :490 and :602, plus the new Crossref subsection;
- the re-targets SourceFinalizationSpec:126 and SourceGateSpec:88-91;
- `LocalSourceRunner` usage text.

**New specs (9):**

| Spec | Tests | Label |
|---|---|---|
| CrossrefFieldRulesSpec | 29 | DEFENSIVE |
| CrossrefTrackedInputsSpec | 12 | OBSERVED, the agent's own expectations |
| CrossrefCounterBudgetSpec | — | — |
| CrossrefDispatchSpec | — | — |
| CrossrefDownstreamRefusalSpec | — | — |
| SourceEvidencePinSpec | — | — |
| CrossrefDeterminismSpec | — | — |
| CrossrefSentinelSpec | — | — |
| CrossrefTestSupport | — | — |

**Catalogs:** 42 counters and 106 tallies, longest 33 characters, pinned literally. The OpenAlex catalogs are pinned at 56 counters and 100 tallies, unchanged.

**All eight refusal tests pass** (c3-focused):

| Test | Result |
|---|---|
| T-R1 | J03 bound to a committed part-01 Crossref run: REFUSED UPSTREAM_REFUSED, WRONG_SOURCE, run bytes unchanged |
| T-R2 | The candidate run, and `reopenUpstreams`: refused |
| T-R3 | A SYNTHETIC Crossref run: refused |
| T-R4 | A forged OPENALEX completion: J03 FAILED INTEGRITY UPSTREAM_SOURCE_MISMATCH, nothing published |
| T-R5 | The pin is {REAL_API_SAMPLE, SYNTHETIC} for both readers |
| T-R6 | The gate matrix |
| T-R7 | Mislabelled real files: 5 and 28 MISSING_ID rejects, with empty excerpts |
| T-R8 | The batch ID or a malformed snapshot: REFUSED, exit 2, no run directory |

The `authenticated-orcid` invariance and the sentinel (including an escaped `abstract` key) pass too.

**Gates** (`gates/c3/`, re-read by the orchestrator):

| Gate | Result | Bracket |
|---|---|---|
| **c3-focused** | **exit 0**, 839 succeeded, "All tests passed." | identical, `b258f39a…8f12` |
| **c3-check** | **exit 1**, as allowed. contractTests 733, core 1486, core212 1486, sparkAnalytics 5 passed. hadoop 1314 failed with exactly one `*** FAILED ***`: SourceLineAdversarialSpec "a missing input and an unsupported source are REFUSED, and nothing is written", which is the allowed C4 re-target | identical |

**Interpretations the agent recorded** (all DEFENSIVE, none affecting observed output):
- a null value of a not-stored key counts both NOT_STORED and FIELD_NULL;
- read-only text is not text-checked;
- arrays are checked type first, then text, then selection;
- `[]` container-title counts FIELD_BLANK;
- the units of the sequence and role tallies;
- unmapped nested keys.

The C4 review and the final review assess these.

**Correction to `23` OQ-C2-4:** its premise "J02 counters are created only for non-zero amounts" holds for the **CROSSREF** reducer. The **OpenAlex** reducer, unchanged, does create `DUPLICATE = 0` (C0 baseline). The ruling governs the Crossref expected file only, so it is unaffected.

## C5: the Crossref J02 runs against the independent expected values (`gates/c5/c5-crossref/`)

**Command:** `tools/crossref-runs.sh c5-crossref`
- `--source CROSSREF` over the tracked part-01 (`0835aa50…28ea`), REAL_API_SAMPLE, snapshot `crossref-doi-cohort-2026-11-04`;
- runs: crossref-r1 at R=1, crossref-r2 at R=2, and crossref-r1-again at R=1, a same-tree rerun;
- **all exit 0**; bracket identical (`b258f39a…`).

**`tools/compare-crossref-expected.py`** against `crossref-demo.expected.json` (`ffab569c…`, recorded before C3), under the `23` rulings:
- every named output as a multiset with `<RUN_ID>`;
- counters by the absence rule;
- outcome, policy and snapshot;
- the batch ID appearing in no output byte.

**Result:**
- **crossref-r1: 0 differences. crossref-r2: 0 differences.** Exit 0.
- So all 28 records produce exactly the independently expected lines for works (28), mentions (47), assertions (30), venues (14), stats (42) and field-tallies (23), the counters, and empty rejects, conflicts, associations, institutions and topics.
- R=1 and R=2 are therefore equal as output multisets with the run ID masked.
- **Same-tree rerun:** crossref-r1 and crossref-r1-again have byte-equal output parts (`--same`, 0 problems). This is a byte comparison of the parts, not of the whole run tree.

## C5: strict preservation against the C0 baselines (`gates/c5/`)

**Fresh after-runs** on the C3 tree:
- `regression-runs.sh c5-after`: 8 runs, all exit 0;
- `candidate-demo.sh c5-demo-after`: 6 runs, all exit 0;
- both brackets identical.

**`tools/compare-strict.py`**, cleared by the C0 negative self-test (`22`):
- no label normalization;
- no compressed-counter mask: the printed masked list is empty;
- unclassified files byte-compared.

| Comparison | Result |
|---|---|
| **P3** (real-r1/r2, fixture-r1/r2, identifier-r1/r2; openalex-r1/r2 byte-identical) | **exit 0, problems=0**, 258 files, 48 verified bindings |
| **Demo** (dblp, identifier, candidate-a, candidate-a-r1, candidate-b; source byte-identical) | **exit 0, problems=0**, 290 files, 144 verified bindings |

**No label difference anywhere.** The OpenAlex J02 runs are byte-identical.

**Still to come:**
- C4: the adversarial matrix and re-targets;
- the full check;
- C6: the final integrated check, review and archive.

If C4 surfaces a production defect, C3 is repaired and C5 is re-run.
