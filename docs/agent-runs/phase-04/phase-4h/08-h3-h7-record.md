# 4H H3 to H7: implementation, reviews, runs, preservation and the final check (orchestrator, observed)

## H3 and H4 (hadoop-engineer; order `06-h3-h4-work-order.md`)

**Join enablement, identifier-only:**

| File | SHA-256 |
|---|---|
| `IdentifierObservations.scala` | `4c3a0b40…` |
| `IdentifierJobs.scala` | `a2941ced…` |
| `IdentifierPipeline.scala` | `f3fe5611…` |
| `PublicationGate.scala` (additive: `openDblpExtractEvidenceAccepting`, `openSourceEvidenceOf`, `openIdentifierUpstream`) | `2d1aa592…` |
| `IdentifierPublication.scala` (`identifierEvidenceClasses`, `dblpAccepting`, the codec pairing) | `251f510c…` |
| `PipelineDriver.scala` (documentation) | `84df1666…` |
| `LocalIdentifierRunner.scala` (`--source-type`) | `ecb863d7…` |
| JOBS.md, J03/J04 section | — |

**Byte-unchanged:** `openUpstream`, `openSourceEvidence`, `openDblpExtractEvidence`, `openDblpExtract`, `UpstreamRoles.evidenceClasses` and `RunOutcomeReader.dblp`. **Also byte-unchanged: every candidate file, `modules/core`, and the J01 and J02 sources.**

**The measurement, on the test classpath:**
- `LocalEnrichmentReport.scala` (`6c73b3c7…`);
- `LocalEnrichmentReportSpec.scala` (`4808629b…`);
- `EnrichmentTestSupport.scala`, `CrossrefIdentifierRunSpec.scala`, `IdentifierSourcePairingSpec.scala`.

**Module test changes:** `CrossrefDownstreamRefusalSpec` (T-R1 and T-R3 J03 halves flip; T-R1b, the T-R4 mirror, policy forgery and S3 added) and `DblpRawExtractEvidenceSpec` (the identifier half re-targeted; candidate pins added).

**Gates:**

| Gate | Result |
|---|---|
| `h3-focused` (`gates/h3`) | exit 0, 904 of 904, bracket identical |
| `h3-focused` after ruling R-H3-1 (`gates/h3-2`) | exit 0, 904 of 904, bracket identical |

**Ruling R-H3-1:** comment and documentation text only. JOBS.md's 4G Crossref barrier sentence (superseded for J03/J04; candidates still refuse) and the "Step 2" sentence, and the `IdentifierCounters.scala:30` comment. JOBS.md is now `fc8a4e54…` and `IdentifierCounters.scala` is `c4a67527…`.

## The A-8 entity-resolution consult review: CONFORMS

- `LocalEnrichmentReport` implements policy `0ae20590…` rule by rule, and checks the policy hash before measuring anything.
- All six implementer interpretations are judged acceptable: refusal staging, the stricter R-1 and R-2, the J5(e) reading, the orcidSet order, and NONE being unreachable.
- **Findings:**
  - 1 and 2 (LOW, policy text; future label): §2.2 omits `groups.subjectKind`, which R-8 needs; the stricter R-1 is unrecorded as an FC item.
  - 3, 5 and 7 (INFO): no action.
  - 4 (LOW, test gaps): repaired by H4-R1.
  - 6 (INFO, orcidSet compared as a set): passed to H5.

## H4-R1 (hadoop-engineer, test-only)

- New `EnrichmentPolicyEdgeSpec.scala` (`a57de996…`), 9 tests, covering ER finding 4 (a) to (f).
- `h4r1-focused` (`gates/h4-r1`): exit 0, 913 of 913, bracket identical. No production file changed.
- **(d) partly covered:** the FAILED branch of `fromFacts` cannot be reached, because every invariant holds on any computed measurement. The invariant checker (7 broken cases) and the exit-code mapping are tested directly.
- The orchestrator **declined** a test seam in the reviewed file. This is a limitation.

## H5 (test-engineer; order `07-h5-work-order.md`)

**New specs:**
- `CrossrefEnrichmentAdversarialSpec.scala` (`5845b36a…`), 25 tests. It pins the expected file, vectors, policy, provenance and S2 sample first. It builds every run from tracked inputs, compares J03/J04 and the full measurement with the frozen expected file, runs all vectors and refusals, and checks determinism.
- `EnrichmentCandidateRefusalAdversarialSpec.scala` (`872f804a…`), 4 tests. Self-consistent Crossref, raw and raw-plus-Crossref candidate chains are REFUSED before any write: no run directory, root, manifest or job, and the upstream trees are byte-identical. The control succeeds.

**Modified:**
- `LabelPrescanAdversarialSpec.scala` (`870cd5e7…`): `:318-335` is re-targeted to H-2/H-3 (SUCCEEDED; REAL_RAW_EXTRACT recorded; derived REAL_SAMPLE_DERIVED; public `openDblpExtract` still refuses; a SYNTHETIC twin control). An explicit candidate pin is added. The old `:306-316` and `:337-364` are unchanged.
- `HadoopTestWiringSpec.scala`.

**Differences from the frozen H2 expectations: none.** The H2 files are re-verified unchanged.

**Gates:**

| Gate | Result |
|---|---|
| `h5-focused` | exit 0, 626 of 626 |
| `h5-check` (`sbt check`) | exit 0, 0 `*** FAILED` |

Both brackets are identical.

**Retention note:** `gates/h5/h5-check.out.txt` and `h5-focused.out.txt` contain two ORCID strings printed by pre-existing tests. One is the 4D identifier demo over the tracked DBLP S2 sample, a string already in committed Phase 3 records; the other is ORCID's documentation example iD. They are not Crossref-derived. They are **flagged for the commit decision** under H-7 and left byte-unchanged.

## H6 (orchestrator, final tree; `gates/h6`)

| Check | Result |
|---|---|
| `enrichment-runs.sh h6-enrich` | 15 steps exit 0: s2-r1/r2, s1-r1/r2, xr-r1/r2, ir-s2-r1/r2, ir-s1-r1/r2, the two same-RunId reruns, and reports r1, r2 and again. Bracket identical |
| `compare-enrichment-report.py` against the frozen expected file (r1, r2, again) | **problems=0**, exit 0. The negative control (one class count changed) exits 1 |
| Identifier determinism | IR-S2 and IR-S1 same-RunId reruns are byte-equal. R=1 against R=2 gives equal output multisets after RunId masking (76 and 160 lines) |
| Strict preservation against H0 (`phase-4g/tools/compare-strict.py`, unchanged) | regression **0 problems** (258 files, 48 bindings); candidate demo **0** (290 files, 144 bindings); Crossref J02 **0** (66 files, byte-identical); raw S1 J01 **0** (84 files, byte-identical); no masking |

**Retention:** the gate copies hold no run tree. The three reports hold IDs, classes, numbers and SHA-256 values only.

## H7: final integrated check (`gates/h7`; one bracket; final tree)

| Command | Result |
|---|---|
| `offline-sbt.sh check` | **exit 0**, 0 `*** FAILED`. markTestRun: contractTests 742, core 1486, core212 1486, hadoop 1542, sparkAnalytics 5; 0 each for entityResolution, rag, services and storage. All Passed |
| Dataset suite | **exit 0**, "Ran 1191 tests … OK" |
| `validate_manifest.py` | **exit 3**, "STRUCTURAL VALIDITY: PASS". Output and exit are **byte-identical** to the 4G final check (`phase-4g/gates/c6-2`). Readiness is still BLOCKED; this is not a readiness pass |
| Bracket | 534 paths, identical=yes, `58b18a8d…e7` |

**State:** HEAD `cd53f45`, 0 staged, `datasets/**` unchanged. The 614 4G files are untouched.
