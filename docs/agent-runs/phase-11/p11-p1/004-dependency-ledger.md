# Record 004: pending dependency ledger

Author: orchestrator, 2026-11-13. Order: record 000 §6. Every "available revision" below is a
revision observed locally on 2026-11-13 (record 001 §2). None of them is an accepted integration
revision, and none is consumed by this checkout. No future SHA, path or command is invented: where
an interface is not published, the row says so and names the publisher.

| Dep | Producer owner | Required artifact or contract | Available locally | Required accepted revision | Consumer tests (record 002) | Acceptance condition | Rerun command |
|---|---|---|---|---|---|---|---|
| D-P5 | entity-resolution-engineer (policy), domain-engineer (code), hadoop-engineer (decision and resolution runs) | Accepted resolution contract: `match-decision`, `researcher`, `researcher-membership` semantics and a published resolution run that maps mentions to researcher IDs | Phase 5 is OPEN: HEAD `07c494e`, local `main` `f8dc8b4`; nothing accepted for integration | NOT YET PUBLISHED | A13, A15, B10 (aggregation), D05 | Human acceptance of Phase 5 plus a committed resolution output contract | NONE until published; publisher: entity-resolution-engineer and hadoop-engineer |
| D-P6 | spark-engineer | Researcher-level graph: edge builder (self-pair drop, consolidation, windows), metrics `P,C,T,A,M,W` with M work IDs, components, shortest path, community method, bridge measure, coreness; definitions for AS-1..AS-8 (record 003 §2); a public entry point callable from a test | `~/ScholarChain-phase06` at `234cc8c` with UNCOMMITTED changes (Phase 6 record 34: awaiting human acceptance); no commit exists | NOT YET PUBLISHED | A15, B06-B18 | Committed, human-accepted Phase 6 revision; written answers to AS-1..AS-8 | NONE until published; publisher: spark-engineer |
| D-WIRE-SPARK | build-engineer | A `tests/**` source root wired into `sparkAnalytics` Test (Scala 2.12, `core212`), e.g. the pattern used for `tests/adversarial/hadoop` (`build.sbt:166-169`). Scala boundary: the root compiles under 2.12 only and must not pull `core` or any Scala 3 artifact | not present at `234cc8c`; analogous wiring exists for storage (`9dd4f11`), embedding (`3fba7b0`) and rag-runtime (`46f0428`) on their own branches | NOT YET PUBLISHED | B06-B18 once D-P6 exists | Structural work order to build-engineer, `sbt check` exit 0, code review APPROVE | NONE until wired; publisher: build-engineer |
| D-P7 | storage-engineer | Storage ports, adapters, loaders; idempotent reload; conditional-write behavior; Neptune/DynamoDB fakes or local stand-ins | `phase-07-storage-local` `9dd4f11ae5c3eaf6f1abf4079a59b4717c205114` (P7A `e0fb89f` + P7B) at the record 001 observation; the branch then advanced during this session to `47c79145031883a05dde1c192923395282ed194c` (parent `9dd4f11`, "add per-resource load locks", WO-7C-1), observed 2026-11-13 after record 008. Accepted as LOCAL PREPARATION ONLY; unmerged; D-1..D-6, PD-7B-1..4 and PD-7C-1..3 open | NOT YET PUBLISHED as integrated | C01-C03, E01, E02 | Human merge decision into an integration revision | NONE in this checkout; publisher: storage-engineer, with human merge |
| D-P8 | storage-engineer (vector load paths) with the Phase 8 embedding owner of record | Vector metadata record (key, model version, text hash, dimension), skip-unchanged rule, rebuild rule | `phase-08-embedding-local` `3fba7b012be5c8cd7f4ec4578511fa4d8d397a36` (P8-L1 `33ca7b0`, docs `eed8da8`, P8-L2), accepted as LOCAL PREPARATION ONLY; unmerged; P9 record flags `eed8da8` authorization for reconciliation | NOT YET PUBLISHED as integrated | C04-C06, E03 | Human merge decision and reconciliation of the `eed8da8` flag | NONE in this checkout |
| D-P9 | rag-engineer | Claim verifier with statuses VERIFIED / PARTIALLY_SUPPORTED / UNSUPPORTED / CONFLICTING; structured-output retry bound; injection handling; evidence bundle assembly | `phase-09-rag-local` `46f0428f3a94d16a22fbbd1c514ae70c2610c034`, accepted as LOCAL PREPARATION ONLY (synthetic); unmerged; KL-1, KL-2, KL-4..KL-6 open | NOT YET PUBLISHED as integrated | D02-D09 | Human merge decision; verifier API consumable from a wired `tests/**` root | NONE in this checkout |
| D-P10 | service-engineer | REST routes, auth, error model (400/401/403/504), idempotency keys, log redaction | `~/ScholarChain-phase10-services` at `46f0428`, contract revision 6 approved (CR-0f); implementation not started; nothing committed | NOT YET PUBLISHED | E01, E07, E08 (runtime logs) | Committed, accepted Phase 10 | NONE until published |
| D-SNAP | human (merge decision), orchestrator (records) | One integrated committed snapshot through Phase 10 (see §2) | none | NOT YET PUBLISHED | all BLOCKED rows; full Phase 11 review | §2 | NONE until the snapshot exists |

## 1. Rules for consumers

- A row moves to executable only when its producer revision is committed and accepted, and the
  needed test wiring exists. Until then its tests stay fixture-only (record 003) and are not
  written as passing placeholders.
- Expected values are recomputed from the accepted definitions if they differ from AS-1..AS-8 and
  the change is recorded; they are never adjusted to match observed output.

## 2. Snapshot required for the eventual full Phase 11 review

The integrated Phase 11 verdict (README:1660-1747) needs ONE committed snapshot through Phase 10,
naming at least:
- accepted domain contract revision (`modules/core`, both build variants);
- accepted ER policy revision and the accepted resolution run (Phase 5);
- accepted dataset manifest and graph-export revision (Phases 3-4);
- accepted graph revision with the AS-1..AS-8 definitions (Phase 6);
- accepted storage, vector metadata and embedding-model revisions (Phases 7-8);
- accepted runtime, prompt and verifier revisions (Phase 9);
- accepted API revision (Phase 10).
All Phase 11 tests rerun on that snapshot. Any owner repair after a run invalidates the affected
results, which are rerun before review. A local preparation review (this order) cannot establish
the integrated verdict.
