# 4F step 3 repair R1: hadoop-engineer report (summary, recorded by the orchestrator)

**Order:** `40`, under `39` R-3a, R-3b and R-3c. **Status:** COMPLETE.

## Gates (`modules/hadoop/target/4f/s3-2`, copied to `gates/s3-2/`)

| Gate | Result | Bracket |
|---|---|---|
| **s3-focused** | **exit=0**: 768 succeeded, 0 failed, "All tests passed." | identical=yes, `790accb9…`, 481 paths |
| **s3-check** | **exit=1**, as expected. contractTests 709, core 1461, core212 1461, sparkAnalytics 5 passed. hadoop: 1223 tests, 12 failed | identical=yes, same snapshot |

The orchestrator counted 12 `*** FAILED ***` lines. They are exactly the 12 step-4 adversarial tests listed in `39`; LocalRunSupervisorSpec now passes. The earlier `gates/s3/` (exit 1 in both gates) is kept.

## Repairs

**R-3a:** LocalRunSupervisorSpec.scala:237-238 now has a comment and `pair.budget=7`.

**R-3b (JOBS.md, original line numbers):**
- :283 says `pairsPublished` is the pair gate's answer for a foreign completion;
- :643 reads "F7 … closed in 4F";
- :832 and :1068 drop F7 and F8 from the carried lists.

**R-3c:**
- **The class:** `EvidenceClass.RealRawExtract("REAL_RAW_EXTRACT")` (PipelineDriver.scala:22-35), with its meaning in the Scaladoc. The existing classes are unchanged.
- **The runner:** `LocalPipelineRunner.scala` (a test-classpath runner) changed in its usage Scaladoc only, because its parser already calls `EvidenceClass.fromWire`. This is the closed-list addition recorded in `44`.
- **JOBS.md** :42 and :334 now name the class. :42 gains the sentence "REAL_RAW_EXTRACT runs are not validated as downstream identifier or candidate inputs in 4F". No other JOBS.md line lists the J01 classes.
- **Downstream sets are unchanged in effect.** The identifier and candidate gates' DBLP set, `UpstreamRoles.evidenceClasses(DblpExtract)`, was `EvidenceClass.values`. It is now **pinned** to the explicit Set(REAL_RESERIALIZED, SYNTHETIC) (IdentifierPublication.scala:89-95). Its users:
  - RunOutcomeReader.dblp (:443), used by openDblpExtract;
  - the identifier-completion parser (:202);
  - CandidateUpstreams (CandidatePublication.scala:186-190);
  - the candidate-completion parser (:413).

  The source and identifier class sets are unchanged.
- **New spec `DblpRawExtractEvidenceSpec` (6 tests):**
  - the wire set is pinned;
  - the runner accepts the class;
  - a J01→J07→J08 run over the raw subset with the declarations SUCCEEDED: 32 accepted, TEAMS 32, pair budget and EMITTED_PAIR 239, and openPairs accepts it;
  - the manifest and outcome record the class;
  - an identifier run bound to it is REFUSED UPSTREAM_REFUSED, writing run-outcome.json only, which is existing behaviour;
  - a candidate run is REFUSED UPSTREAM_REFUSED with no run directory.

## Files against the base

`sha256sum -c base.pre.sha256` lists 41 FAILED lines:
- the 10 `datasets/**` files from step 1;
- the 5 core files from 2c;
- JOBS.md;
- 13 main and 12 test files in `modules/hadoop`, including LocalPipelineRunner and LocalRunSupervisorSpec.

No `tests/**` file is in the list.

**New hadoop test files:**
- DblpTypeRulesSpec (351 lines);
- DblpCounterBudgetSpec (86);
- IdentifierLabelPrescanSpec (264);
- CandidateLabelPrescanSpec (185);
- DblpRawExtractEvidenceSpec (126).

## Risk carried

A REAL_RAW_EXTRACT run cannot feed J03 or J05 in 4F. That is by design, so step 5 runs no identifier or candidate run over the re-cuts.
