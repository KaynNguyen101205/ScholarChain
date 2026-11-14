# Integration dependencies, revised for the implemented CLI (orchestrator)

This record supersedes record 04's rerun command, which named a CLI that was then unimplemented. Record 04's rows D1–D6 stand, updated below. **Status of real integration: NOT RUN.** The only real-mode run so far is local run C (record 13). It was refused with `MAPPING_SOURCE_UNAVAILABLE` (runner exit 3), and it wrote no output.

## Revisions observed (read-only, 2026-11-13, git object store shared by the worktrees)

- `f4771b29d61f7a14d4fd60b98971f00265a47e19` and `6b9f5c9e6573b95f1bfca65a21f56f8847495374` (Phase 5 resolution reader and acceptance) are ancestors of local `main`.
- Local `main` is `37eb4e5bf53406090e9ae42c1b41ad111adce57d`. It is unpushed and Phase 5 is open. It descends from baseline `234cc8c`.
- At `37eb4e5`, `modules/entity-resolution/policy/researcher-resolution-v1.md` has SHA-256 `d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53`, which equals `ResolutionAcceptance.Production.Accepted` (record 03).
- At `37eb4e5`, the Spark sources include `ResolutionReader.scala`, `ResolutionAcceptance.scala` and `ResolutionNio.scala`.
- **None of these is in this worktree's baseline `234cc8c`**, which is kept by human decision 1.

## Dependencies

| # | Producer owner | Artifact / contract | Required revision | Observed | Consumer in this worktree |
|---|---|---|---|---|---|
| D0 | Human (baseline), then spark-engineer | A baseline that contains the Phase 5 reader, then a `ResolutionMappingSource` implementing the `MentionMapping` seam over `ResolutionReader.open` | Phase 5 accepted by a human, at a commit that contains `f4771b2` + `6b9f5c9` (currently `37eb4e5` on unpushed local main) | **NOT IN BASELINE.** `CollabGraphJob.ProductionResolver` returns `MAPPING_SOURCE_UNAVAILABLE` for `--mapping-kind resolution` even when every argument is supplied. | `CollabGraphJob.ProductionResolver` / `MentionMapping` |
| D1 | hadoop-engineer (J11 run); semantics entity-resolution-engineer | Accepted researcher-resolution run dir with run ID and snapshot (authorship-v1 with researcherId, researcher-v1, researcher-membership-v1, researcher-count-v1, resolution-run-completion-v1) | Policy `researcher-resolution-v1` sha256 `d537eacd…fe53` | Policy bytes on main equal the accepted hash. **A real run dir for this consumer is not selected or verified.** | `ResolutionMappingSource` (to be written, D0) |
| D2 | hadoop-engineer | J09 `graph-export-manifest-v1` export over the **same** DBLP J01 upstream run and snapshot as D1 | upstreamRunId and snapshot equal to D1's DBLP_EXTRACT upstream | **NOT VERIFIED TO EXIST.** The committed fixtures S1 and S2 are not bound to any J11 run. | `ExportInput` over unchanged `GraphExportReader.open`; `MAPPING_NOT_BOUND` enforces the match |
| D3 | entity-resolution-engineer (semantics), domain-engineer (code) | `work-link-v1` canonical work merge | Any accepted version | **NOT PUBLISHED.** Identity canonicalizer v0 is used (DBLP-only, human decision 2), and the specs assert it. | `WorkCanonicalizer` |
| D4 | entity-resolution-engineer | Real rule for works with non-accepted mentions in collaboration metrics | Any accepted version | **NOT PUBLISHED.** The fixture-only `FX-COMPLETE-WORK-0` is applied and labelled in the manifest and outputs. | `CollabGraph` work inclusion |
| D5 | domain-engineer | Core output contracts for Phase 7/8 (edges, metrics, communities, bridges, paths, manifest, summaries) | New versions | **PROPOSAL ONLY.** Spark-local `collab-metrics-v0` DRAFT schemas (record 13); `collab-summary-v0-PROPOSAL`. | Storage loaders (Phase 7), embedding (Phase 8) |
| D6 | spark-engineer (S3 reader), infra-engineer (EMR) | S3/EMR read of resolution runs and bounded EMR run | — | **NOT IMPLEMENTED / NOT AUTHORIZED.** `ResolutionReader` is POSIX-only. | — |

Every output row carries:
- `graphRunId`;
- the mapping columns `mappingKind`, `mappingLabel`, `mappingPolicyVersion` and `mappingRunId`;
- the export's `upstreamRunId`;
- supporting work IDs per edge, max-coauthor work and path hop.

## Rerun command (implemented CLI; refuses today)

Run after D0, D1 and D2 exist:

```
cd ~/ScholarChain-phase06 && sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 \
  "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun \
   --export <D2: J09 export root> --mapping-kind resolution \
   --resolution-run <D1: J11 run dir> --resolution-run-id <D1: run-…> --snapshot <D1: snapshot> \
   --windows 2020-2020,2021-2021,2020-2021 --compare 2020-2020>2021-2021 \
   [--path-pairs-file <tsv>] [--supplied-partition-file <tsv> --supplied-partition-label <label>] \
   --graph-run-id <run-…> --checkpoint-dir <dir> --out <dir>"
```

Production entry point for spark-submit: `scholarchain.spark.collab.CollabGraphJob`, with the same flags.

Exit codes:
- 0: COMPLETE.
- 1: written, with failed invariants or readback.
- 2: usage error.
- 3: refusal.

## Expected assertions

- The evidence class is `REAL_SAMPLE_DERIVED`.
- The mapping policy recorded in the manifest is sha256 `d537eacd…fe53`.
- The run is refused with `MAPPING_NOT_BOUND` unless the export's upstream run ID and snapshot equal the resolution run's.
- Mention conservation holds: mentions = on included works + on excluded works.
- Researcher pairs equal the J08 pairs mapped through ACCEPTED mentions, with self-pairs dropped and duplicates removed.
- For every window: Σ C = 2|E| and Σ W = 2 Σ weight.
- C ≤ W and M ≤ T.
- 31/31 invariants pass.
- Readback is equal.
- Driver actions are only count, checkpoint, write and the digest list.

## Acceptance evidence still required

- The run manifest and its hash.
- code-reviewer APPROVE of the D0 adapter.
- A human acceptance record.
