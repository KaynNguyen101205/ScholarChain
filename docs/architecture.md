# Architecture and integration boundaries

Local W01 release candidate. No final submission composition is selected. This is a logical architecture backed by separately scoped producer evidence, not a diagram of a deployed system. Existing local executions, synthetic integration, accepted contracts and future AWS work are identified separately below.

## System structure

ScholarChain separates offline scholarly-data processing from request-time retrieval. Dataset registration supplies source and sample provenance. Hadoop processing extracts works and mentions and constructs intermediate relationships. Entity-resolution stages supply candidates, decisions and resolved researcher identities. Spark consumes compatible exports and resolution outputs to build windowed graph analytics and summaries. Storage and embedding components prepare version-bound material for request-time use. Services must preserve the selected run/window/binding through retrieval, answer finalization and release.

```mermaid
flowchart TD
  A["Registered sources and Hadoop stages"] --> B["Resolution and export contracts"]
  B --> C["Spark graph, evidence and summaries"]
  C --> D["Storage and embedding bindings"]
  D --> E["Query service and verified retrieval"]
```

Arrows indicate intended dependencies. They do not assert that all edges have been exercised together. The concrete identities and missing input closures are documented in [data lineage](data-lineage.md).

## Components, owners and observed scope

| Component | Responsibility and interface | Retained evidence / boundary |
|---|---|---|
| Dataset registration (P3) | Source declarations, acquisition/sample metadata, checksums and permitted-use documentation | Four source declarations and retained sample sidecars are evidenced. Registration alone is not full enrichment execution. |
| Hadoop (P4) | `DblpPipeline.run`; packaged `scholarchain.hadoop.DblpLocalMain` delegates J01/J07/J08 | r2 local sample smoke is retained. This runner stops at J08; it does not supply a complete J09/J11 chain. |
| Entity resolution (P5) | J10 decisions and J11 researcher resolution, with role/schema/policy identities | Historical real offline checks are scoped to pinned cohorts. Receiving-profile registration, match quality and complete upstream agreement remain separate. |
| Spark (P6) | `scholarchain.spark.collab.CollabGraphJob` and `CollabEdgeEvidenceVerifier`; windowed analytics and R4 | b22/4e2 local AQE-off evidence exists. Their results do not establish cluster execution or the full-source work-link successor. |
| Storage (P7) | Publication/localization, binding verification and authority lifecycle | Single b24 unit localized through fake ports; local Degree C1d uses an in-process registry. Physical AWS delivery is not established by either. |
| Embedding and vectors (P8) | Summary parsing, embedding configuration/fingerprint and vector provenance | b24 whole-text readback is evidenced. It is not evidence of embedding generation or physical vector loading. |
| Retrieval (P9) | Plan, obtain scoped evidence, enforce binding and produce answer material | Local fixture/consumer results exist; official B01/B2 remains separate. Do not equate a verified row or Degree fixture with general retrieval quality. |
| Services (P10) | HTTP request admission, P9 invocation, deadline, finalize and final release/replay | C1d local tests exercise specific refusal/retry paths. Real clients, deployed configuration and durable restart require their own receipts. |
| Verification / operations (P11-P15) | Independent checks, infrastructure, packaging, readiness and experiments | Local gates and design reviews support preparation. They are not a selected release, a fresh-clone pass or authorization to provision. |

## Producer-consumer contracts

A consumer must not infer compatibility merely from a filename or a successful producer exit. Its accepted profile must bind producer/source, job, reviewed revision, schema, relevant policy, run identity, required roles and actual artifact pins. A required table may have a verified zero count; an absent table is not equivalent.

The P5 source-backed reconciliation at P5-record335-profile-review-and-record340-reconciliation.md (external retained evidence, not bundled: ../../../outputs/P5-record335-profile-review-and-record340-reconciliation.md), SHA-256 `d8b200f1ee509deb463cee978fcd70861c2c0cbc57160baef246066dae8fc8cf`, confirms J10 `MatchDecisionJob` and J11 `ResearcherResolutionJob`, both using `job-completion-v1`. It proposes ordered `[RUN_MANIFEST, RUN_OUTCOME]` auxiliaries for the new receiving profile. That proposal neither invents a historical INPUT_BINDING output nor retroactively binds a historical wrapper to those auxiliaries.

The last directly read reconciliation accounts for 22/51 locator cells per cohort; 29 cells and a separate J01_VENUES total remain unknown in that receipt. Later metadata/count work must be cited separately before replacing those values. A physical record count must not be presented as a distinct-key count or semantic admission.

## Request-time correctness boundary

The service must keep graph run, window and authority binding consistent through a request. Canonical answer bytes and their D13 digest are distinct from a hash of the whole HTTP response. Finalization does not waive the original release deadline. A retired handle cannot release an answer; ReferenceMismatch has no retry. Other permitted retry behavior must remain within the accepted contract and original budget.

The local C1d acceptance receipt is P7 `docs/agent-runs/phase-07/phase-7c/d13-codec-01/61-degree-local-c1d-owner-acceptance.md`, SHA-256 `58c3424fd6b41ba99a06d801a36d42e071e79f50d2c279e1d8a2a59fc2ec86cb`. Its 140-path manifest is `a1d2d08667c85367d790bbc75f3b59a5beb466bcd33ef14d22f9f78a5657f22c`. M-2 uses a fixed fake clock in one process. It proves neither distributed durability nor restart recovery. See [service limits](service-limits.md) for precise scope and recovery decisions.

## Deployment architecture is a separate input

Neptune, DynamoDB, S3 Vectors and ordinary S3 are separate load/export targets; no local receipt here proves all four are populated. EMR and a service endpoint need separately selected packages, input closures, roles/network configuration and operational evidence. The P13 scripts at `578b50651421f7f1f6d80a0aca6d7179a39f995c` are revision-bound: `deploy.sh` is ECS-specific, not an EMR apply wrapper. A packaging revision cannot silently replace the dataset manifest from another candidate.

The emulator experiment tests the frozen P13 transport over loopback, including conditional PUT and version-specific GET. It does not exercise remote bootstrap/IMDSv2, a graph job, a deployed service or AWS. Its documentation is retained at emulator bonus report (external retained evidence, not bundled: ../../emulator-bonus/report.md).

## Release gaps and evidence index

The [r2 sample draft](../README.md) records the executable local boundary and external Provided JARs. The [README v3](reproducing-agentic-workflow.md), SHA-256 `903fb4103ee4a4546f46d7540810ff347beb3162cd4974545db251a86ce892a5`, supplies proposed reproduction steps; P1 approved its R4 syntax/documentation repair, not an actual clone/build. The [release-input handoff](release-input-handoff.md) retains unchanged grader dispositions.

Missing: one selected release composition; reviewed real receiving profiles and full artifact closure; deployed endpoint/image/configuration; concrete physical loaders and embedding/retrieval receipts; durable authority and resource bounds; authorized fresh-clone results; real integrated/scale/elasticity measurements. Each can advance independently in its owning phase, but none is supplied by this architecture document.

Provenance: linked drafts and the P5 reconciliation were read during P17 documentation work; runtime assertions are retained HQ/producer handoffs. No source implementation, build, test, cloud call or new measurement was performed for this section.

## Portable candidate scope

Historical hashes identify source artifacts, not this relocated successor. External evidence locators are provenance references, not bundled runnable inputs. See [candidate provenance](candidate-provenance.md) for current reporting deltas and pending release verification.
