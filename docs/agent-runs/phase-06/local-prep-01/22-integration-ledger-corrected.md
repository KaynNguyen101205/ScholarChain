# Integration gate ledger, corrected (orchestrator)

**Supersedes the dependency table and expected-assertions framing in record 14.** Record 14 is not edited.

## Correction

Record 14 and the record 20 handoff said that the rerun command works "once D0–D2 exist", and that the run is then expected to give evidence class `REAL_SAMPLE_DERIVED`. That wording could be read as saying D0–D2 alone produce real canonical analytics. **They do not.** With only D0–D2:
- works are still DBLP workIds under identity canonicalization, so duplicates are not merged (gate G3 is open);
- incomplete works are handled by the fixture rule `FX-COMPLETE-WORK-1` (gate G4 is open);
- output schemas are a Spark-local DRAFT (gate G5 is open).

A run with only G1 and G2 satisfied is at most a **narrow real-input test**. It is permitted only when the following hold:
- a human has authorized it;
- its inputs are named;
- its limits are stated in the manifest.

It must never be called integrated or canonical. The evidence class `REAL_SAMPLE_DERIVED` describes where the **input** came from, not the integration level.

## Revisions observed

Observed 2026-11-13, read-only, from the shared object store:
- Baseline: `234cc8ccafaa29a6a35791bcc91c0465b687d8df`.
- Local `main`: `37eb4e5bf53406090e9ae42c1b41ad111adce57d`, unpushed. Phase 5 is OPEN.
- `f4771b29d61f7a14d4fd60b98971f00265a47e19` and `6b9f5c9e6573b95f1bfca65a21f56f8847495374` are ancestors of `37eb4e5`. Neither is in the baseline.
- `researcher-resolution-v1.md` at `37eb4e5` has SHA-256 `d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53`.
- **No `work-link` contract or policy exists at `37eb4e5`.** No match for `work-link`/`WorkLink` was found under `modules/core` or `modules/entity-resolution/policy`.
- No `scripts/` exist at the baseline.

## Gates

| Gate | Producer / owner | Exact artifact | Required revision | Observed | Acceptance status |
|---|---|---|---|---|---|
| **G1** Reader/adapter integration (former D0) | Human: baseline decision. spark-engineer: adapter. | `ResolutionMappingSource`, implementing `scholarchain.spark.collab.MentionMapping` over `ResolutionReader.open(spark, runDir, runId, snapshot)` | A human-accepted Phase 5 commit that contains `f4771b2` + `6b9f5c9`, with policy sha256 `d537eacd…fe53` | Not in baseline. `CollabGraphJob.ProductionResolver` refuses with `MAPPING_SOURCE_UNAVAILABLE`. | NOT STARTED. Blocked on Phase 5 acceptance and a baseline decision. |
| **G2** Upstream-bound researcher mapping and graph export (former D1+D2) | hadoop-engineer (J11 run, J09 export). Semantics: entity-resolution-engineer. | An accepted `researcher-resolution-v1` J11 run directory with run ID and snapshot, plus a `graph-export-manifest-v1` J09 export whose upstream run ID and snapshot equal the J11 run's DBLP_EXTRACT upstream | As G1, plus a J11 run accepted under Phase 5's procedure | No real J11 run selected for this consumer. A bound J09 export is not verified to exist. The committed S1 and S2 fixtures are not bound to any J11 run. | NOT AVAILABLE |
| **G3** Accepted canonical work deduplication (former D3) | entity-resolution-engineer (policy); domain-engineer (core contract) | `work-link-v1` policy and contract | Any accepted version | **NOT PUBLISHED.** Not present at `37eb4e5`. | OPEN. Local work uses identity canonicalization v0 on the J09 workId, under human decision 2 (DBLP universe). |
| **G4** Accepted real unresolved/incomplete-work policy (former D4) | entity-resolution-engineer | Policy text for works with non-ACCEPTED or integrity-rejected mentions in collaboration metrics | Any accepted version | **NOT PUBLISHED.** `researcher-resolution-v1` defines how unresolved mentions are represented, not how incomplete works enter metrics (record 03 §2). | OPEN. Fixture rule `FX-COMPLETE-WORK-1` (record 21) only. |
| **G5** Shared output-contract acceptance (former D5) | domain-engineer; consumers storage-engineer (Phase 7) and Phase 8 | Core contracts for edges, metrics, components, communities, bridges, paths, the run manifest and summaries. Only `coauthor-edge-v1` exists, and `researcher-metrics-v1` holds one community and one bridge score. | New accepted versions | Spark-local `collab-metrics-v0` **DRAFT** and `collab-summary-v0-PROPOSAL`. | OPEN. Proposal only. |
| **G6** S3/EMR execution (former D6) | spark-engineer (an S3-capable resolution reader); infra-engineer (Terraform and approved scripts); deploy-engineer (execution) | An S3 reader for resolution runs, EMR infrastructure, `scripts/<approved>.sh`, a human-approved bounded run | — | `ResolutionReader` is POSIX-only, and no scripts exist. The bounded EMR run is not authorized (USD 25 combined ceiling, not spending authority). | NOT AUTHORIZED |

## Rerun commands per gate

Commands marked *proposed* name things that do not exist yet. They are not runnable today.

- **G1.** *Proposed*, on an accepted Phase 5 baseline: `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "sparkAnalytics/testOnly scholarchain.spark.collab.ResolutionMappingSourceSpec"`. It would be exercised against Phase 5's own synthetic resolution fixtures (`ResolutionRunFixture` at `37eb4e5`).
- **G2.** The implemented CLI, which refuses today with exit 3 `MAPPING_SOURCE_UNAVAILABLE`:
  ```
  cd ~/ScholarChain-phase06 && sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun --export <J09 export root> --mapping-kind resolution --resolution-run <J11 run dir> --resolution-run-id <run-…> --snapshot <snapshot> --windows <w…> --graph-run-id <run-…> --checkpoint-dir <dir> --out <dir>"
  ```
- **G3 and G4.** No command can exist until the policies are published. The consumer change would be a `WorkCanonicalizer` bound to `work-link-v1`, and an incomplete-work rule bound to the accepted policy version, each recorded in the manifest.
- **G5.** No Spark command. It is a domain-engineer contract task, then a Phase 7 loader test against the accepted contract.
- **G6.** None until infra-engineer authors approved scripts and a human approves the run.

## Permitted evidence claims

| Gates satisfied | What may be claimed | What may not be claimed |
|---|---|---|
| None (today) | "Fixture-verified local implementation. SYNTHETIC known graph (runs 60680, 60682). SYNTHETIC_DERIVED S2 (real mention rows plus a synthetic mapping; runs 60681, 60683)." | Any real researcher identity, any real collaboration metric, or integration. |
| G1 only | "The adapter decodes accepted-contract resolution runs (on Phase 5's synthetic fixtures)." | Real analytics. |
| G1 + G2, with human authorization of a narrow test | "Narrow real-input test: real DBLP mention rows with an accepted researcher mapping, DBLP-identity works (no work dedup), incomplete works handled by the **fixture** rule FX-COMPLETE-WORK-1, DRAFT output schemas." Every one of these limitations must appear in the manifest. | "Canonical", "integrated" or "accepted analytics". |
| G1–G4 | "Real canonical collaboration analytics, local POSIX, under the named accepted policies." | Downstream-contract conformance, or EMR scale. |
| G1–G5 | The above, plus "outputs conform to accepted shared contracts" for Phase 7/8 consumption. | EMR scale. |
| G1–G6 | The above, plus "bounded EMR run", with its run evidence. | Anything beyond the run's declared bounds. |

Human acceptance is a separate gate at every level.

## Implementation consequence

Routed in SP-3 (record 23): the manifest must state the integration level and the open gates explicitly. A run with evidence class `REAL_SAMPLE_DERIVED` must refuse to apply a fixture incomplete-work rule unless it is explicitly authorized. Then a real-input run cannot be mistaken for integrated output, even after G1 lands.
