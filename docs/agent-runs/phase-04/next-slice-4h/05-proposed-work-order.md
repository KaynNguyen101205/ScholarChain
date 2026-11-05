# Phase 4H proposed work order (orchestrator; NOT authorized until H-8)

**Design:** `04`. **Every stage is offline.** No acquisition, cache read, network, AWS or Terraform. Stage, commit and push only on separate human authorization.

**Build variants:** hadoop and tests are Scala 3 against `core`. `modules/core` stays unchanged, and both `core` and `core212` are exercised by `sbt check`.

| Stage | Owner | Work | Gate |
|---|---|---|---|
| **H0. Baseline** | orchestrator | Verify `cd53f45`, the empty index and the 614 local files. Make 4H copies of the run tools (BASE `cd53f45`, `run-4a…`). Baseline runs (`04` §7) in `target/4h/h0-*`. The strict self-test plus n7 | all runs exit 0; n1 to n7 fail at their sites; brackets identical |
| **H1. Policy** | entity-resolution-engineer | Write `modules/entity-resolution/policy/dblp-crossref-field-comparison-v1.md` exactly per `04` §3 and §6 as the human ratifies it (H-6) | code-reviewer APPROVE; human ratification; hash recorded |
| **H2. Independent expectations** | test-engineer | The generator, the expected file, the vectors file and the contracts characterization vector (`04` §5), before any 4H implementation | `--check` exit 0; regeneration byte-identical; negative `--check` exit 1; hashes recorded in `gates/t-record` with `modules/hadoop` and `modules/core` clean |
| **H3. Join enablement** | hadoop-engineer | `04` §2, plus module tests (`04` §7). H-2 and H-3 if approved | focused hadoop tests exit 0; candidate refusal before any write proved |
| **H4. Measurement report** | hadoop-engineer | `04` §8 option C (`LocalEnrichmentReport` and spec on the test classpath); JOBS.md | focused tests exit 0 |
| **H5. Adversarial** | test-engineer | the enrichment adversarial spec (vectors, the expected-file comparison with the hash pinned first); the H-2 re-targets; HadoopTestWiringSpec entries | focused adversarial tests exit 0; then `sbt check` exit 0 |
| **H6. Runs and preservation** | orchestrator | IR-S2 and IR-S1 at R=1 and R=2 plus a rerun; compare with the expected file; the report; strict preservation against H0 | 0 differences; byte-equal rerun; strict problems=0 |
| **H7. Final check and review** | orchestrator, code-reviewer | `sbt check`; the dataset suite; the validator byte-equal; the delta review; the archive | APPROVE; then human acceptance |

**Failure and repair:**
- Any change outside the closed edit list in `04` §2, §5 and §8 is BLOCKED-ON, back to the orchestrator and then the human.
- A repair never edits a recorded expectation silently. A regeneration is a ruling that keeps both hashes.
