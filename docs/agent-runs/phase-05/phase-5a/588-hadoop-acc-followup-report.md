# Record 588: hadoop-engineer 5A-HE-ACC-2: review 583 findings 1–3 fixed (order 584)

Stored by the orchestrator.

**Orchestrator verification (observed):**

| File | sha256 |
|---|---|
| `ResolutionPipelineSpec.scala` | 5d1a76f1… |
| `ResolutionGateSpec.scala` | 6ad5f9f1… |
| `ResolutionAcceptanceSpec.scala` | c7db69f7… |
| `JOBS.md` | 1575e21f… |
| Main `ResolutionAcceptance.scala` (unchanged) | 6b60e4a1… |
| Order diff `588-hadoop-acc-followup.diff` | 8a840dfb… |

- **Mutation run** (Production emptied, then restored by Edit): "Tests: succeeded 85, failed 6", "*** 6 TESTS FAILED ***", including both new public-entry tests.
- **`sbt check`** (`588-sbt-check.log`): `[success] Total time: 769 s`; 0 `[error]`; markTestRun all Passed: contractTests 2,210, core 2,526, core212 2,526, hadoop 2,249, sparkAnalytics 181, others 0. Marker 2026-11-11T18:35:02Z.

**Owner's changes:**
- **Finding 1:**
  - (a) `ResolutionPipeline.run` with the live accepted policy lists no X-9; the DRAFT fixture control lists X-9.
  - (b) The public `openResolution` does not refuse POLICY_NOT_ACCEPTED for d537eacd…, and still refuses the DRAFT hash.
  - Neither asserts commit or acceptance, so SD-13 is not pinned.
- **Finding 3:** the class scan requires the accepted hex in exactly `ResolutionAcceptance$Production$.class`.
- **Finding 2:** two one-line `JOBS.md` hunks:
  - 1647: the header is re-pinned to d537eacd…, ACCEPTED, citing the acceptance record;
  - 1981: "Production is exactly {d537eacd…}".
- **Owner risk:** under the mutation, the new class-scan control was masked by the earlier source-scan assertion in the same test.
- **Owner note:** the new public-run test commits a SYNTHETIC run under Production into git-ignored `target/resolution-pipeline/acc-public-live`. This is the SD-13 gap, and the test does not assert it.

**Next:** code-reviewer review of this diff (order 589).
