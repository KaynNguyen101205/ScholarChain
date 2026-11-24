# Record 002: continuation handoff, frozen expectations and planned work orders

Author: orchestrator (session rooted at `/home/namkhanh/ScholarChain`), 2026-11-12 (CST).
Not a human decision and not an acceptance. The next orchestrator session, opened in this worktree,
continues P8-L1 (record 000) from here.

## 1. Why the session must change

The guard decides write permission from `CLAUDE_PROJECT_DIR` and blocks subagent writes outside the
project (`docs/agents.md`, "Writes outside the project"). The session that wrote records 000-002 has
`CLAUDE_PROJECT_DIR=/home/namkhanh/ScholarChain`, so no specialist can write
`/home/namkhanh/ScholarChain-phase08-embedding` from it. Re-rooting a running session is not a
documented way to change the hook's project directory, and "a session started inside a linked
worktree treats that worktree as the project root". So:

```bash
cd ~/ScholarChain-phase08-embedding && claude
```

First message to paste into the new session:

```text
Continue work order P8-L1. Read docs/agent-runs/phase-08/p8-l1/000-human-work-order-p8-l1.md,
001-orchestrator-checkpoint.md and 002-continuation-handoff-and-plan.md, verify the checkpoint
(branch phase-08-embedding-local, baseline 234cc8ccafaa29a6a35791bcc91c0465b687d8df), confirm
CLAUDE_PROJECT_DIR resolves to this worktree, then execute section 4 of record 002.
```

The new session's first check: `echo "$CLAUDE_PROJECT_DIR"` must print
`/home/namkhanh/ScholarChain-phase08-embedding`, and `git rev-parse --show-toplevel` must agree.

## 2. Frozen fixture specification and expected counts (set before any implementation)

The orchestrator fixes these expectations from the fixture specification alone, before any code
exists. Observed values are recorded separately and are never edited to match.

### Fixture `p8-l1-fixture-v1` (synthetic text only)

Six input units, each rendering to exactly one chunk under `chunk-v1` (every rendered text is below
the chunk limit by construction):

| # | Logical index | Unit |
|---|---|---|
| 1 | `researcher-profile-v1` | synthetic researcher R1 |
| 2 | `collaboration-community-v1` | synthetic community C1 |
| 3 | `paper-abstract-v1` | synthetic work W1 (synthetic summary, not a real abstract) |
| 4 | `collaboration-path-v1` | synthetic path R1 -> R2 -> R3 |
| 5 | `topic-institution-summary-v1` | synthetic topic T1 / institution I1 |
| 6 | `researcher-profile-v1` | exact duplicate of unit 1 (same inputs, same rendered text) |

### Model configurations

| Name | Indexes | Provider / model / version | Declared dimension | Behavior |
|---|---|---|---|---|
| `A` | all five | `fake` / `fake-hash-a` / `1` | 8 | normal |
| `C` | the four indexes other than `topic-institution-summary-v1` | `fake` / `fake-hash-b` / `1` | 8 | normal |
| `C` | `topic-institution-summary-v1` | as `A` | 8 | normal |
| `D` | `researcher-profile-v1` | `fake` / `fake-hash-c` / `1` | 8 | fault-injected: returns 16 values |
| `D` | the other four | as `C` | 8 | normal |

### Expected results

Each run is a separate process invocation against one persistent local state directory, in the
order A, B, C, D.

| Count | Run A (`A`) | Run B (`A` again) | Run C (`C`) | Run D (`D`) |
|---|---|---|---|---|
| input units | 6 | 6 | 6 | 6 |
| unique units | 5 | 5 | 5 | 5 |
| duplicate inputs (within run) | 1 | 1 | 1 | 1 |
| already current (skipped) | 0 | 5 | 1 | 4 |
| embedding calls (units sent) | 5 | 0 | 4 | 1 |
| vectors written | 5 | 0 | 4 | 0 |
| rejected | 0 | 0 | 0 | 1 (dimension mismatch, permanent, 1 attempt) |
| generations created | 5 | 0 | 4 | 1 (incomplete, not selected) |
| selected generation changed | 5 (initial) | 0 | 4 | 0 |
| process exit | 0 | 0 | 0 | non-zero, documented |

Invariants:

- Run B: vector keys, text hashes, selected generations and per-index counts equal Run A's.
- Runs A-D: text hashes are identical in every run (rendering does not depend on model or run ID).
- Run C: `topic-institution-summary-v1` keeps the Run A generation and count; the four Run A
  generations of the changed indexes remain on disk for inspection (9 generations total after C).
- Run D: `researcher-profile-v1` stays on the Run C generation; the failed `fake-hash-c` generation
  is retained and marked not selectable (10 generations on disk after D).
- Query check after Run C: a `researcher-profile-v1` query embedded with `A` is refused
  (fingerprint mismatch); with `C` it returns unit 1's vector key as top-1. This is fake-contract
  evidence only, not semantic quality.

## 3. Design constraints carried into every work order

- Synthetic text only. No AWS SDK, network, LLM, provider call, or data acquisition.
- Identity layers kept distinct: logical document ID (no text hash, no run ID, no model), content
  revision (SHA-256 of the exact UTF-8 bytes embedded), compatibility fingerprint (every field that
  changes vector meaning: provider, model ID, model version, dimension, distance metric,
  normalization, input type, data type, render/chunk policy version), physical generation (logical
  index plus fingerprint), run ID (provenance only).
- Vector key deterministic from logical document ID, chunk ordinal and content revision. A write of
  an existing key with different text in one generation is a recorded collision failure, never an
  overwrite.
- Dedup and "already current" require equal content revision **and** equal complete fingerprint.
  Equal dimension alone never qualifies.
- A generation is selected only after completeness (every eligible unit present) and compatibility
  (every vector's fingerprint and dimension match) checks pass; selection is an atomic pointer swap;
  a failed rebuild leaves the previous selection.
- Full text in a local document store addressed by `local://` pointers, labeled local; vector
  metadata is compact and carries no long text.
- Local event log labeled `LOCAL-ONLY, RunLedger-compatible, not the Phase 7 RunLedger contract`.
- Deterministic fake embedder: documented algorithm from SHA-256, versioned; no `hashCode`,
  no `Random` without a fixed documented seed, no time.
- Temporary seams live under packages documented as LOCAL PREPARATION P8-L1, not integration
  contracts.

## 4. Planned work orders (execute in the new session)

Order: 4.1 and 4.2 in parallel; 4.3 after 4.2; 4.4 after 4.1 and 4.3; orchestrator runs (4.5);
4.6 review; repairs routed to owners; final `sbt check`.

### 4.1 build-engineer: test wiring (structural only)

Add to the `rag` project, mirroring the hadoop precedent:
`Test / unmanagedSourceDirectories += (ThisBuild / baseDirectory).value / "tests/adversarial/embedding/src/test/scala"`
and the matching `src/test/resources` directory. No dependency, version or alias change. Gate:
`sbt check`. Scala boundary: not touched (`rag` is Scala 3; `core212` untouched).

### 4.2 storage-engineer: `modules/storage/**` only

Package `scholarchain.storage.embedding` (LOCAL PREPARATION P8-L1). Implement: work-unit and
compatibility-fingerprint types, an `EmbeddingProvider` port (implemented by rag), the bounded
durable manifest queue (atomic file writes, states, attempt counts, retry limit, failure records,
resume after interruption), the local document store, the fake vector sink with validation
(dimension, finite, non-zero for cosine, metadata schema and size limits, key/text collision),
generation build/validate/select, query fingerprint check, the local event log, and the ingestion
orchestrator returning the counts in section 2. Module-local tests for every item in order §6 that
storage owns. Must not depend on rag. Gate: storage tests, a bounded local load test, `sbt check`.

### 4.3 rag-engineer: `modules/rag/**` and `prompts/**` only

Package `scholarchain.rag.embedding` (LOCAL PREPARATION P8-L1). Implement: render templates v1 for
the five document types, `chunk-v1` policy document, the deterministic fake embedder (with a
fault-injection mode for tests and Run D), the frozen fixture `p8-l1-fixture-v1`, compact
semantic-context format, the runnable entry point
(`sbt "rag/runMain scholarchain.rag.embedding.LocalEmbeddingMain ..."`), and the credential-free
provider configuration example (fake default; Bedrock selectable; Voyage explicit fallback; real
execution disabled; placeholders only; quota UNVERIFIED; USD 25 combined budget note). Module-local
tests. Gate: rag tests, `sbt check`.

### 4.4 test-engineer: `tests/adversarial/embedding/**` only

Independent black-box and cross-module tests against the storage and rag public surface, including
restart/reordering determinism, collision, same-dimension model change, dimension mismatch,
non-finite values, malformed metadata, interrupted queue resume, bounded retries, failed rebuild,
pointer/hash integrity. Report exact counts; leave failing tests in place and name the owner.

### 4.5 orchestrator: fixture runs A-D and query check

Fresh state directory under `docs/agent-runs/phase-08/p8-l1/runs/` (or scratch, archiving summaries
only), one `sbt` process per run, raw output, exit codes and run summaries archived; compare with
section 2.

### 4.6 code-reviewer

Read-only review of the full diff against `234cc8cc`, test output and run evidence. Orchestrator
stores the verdict.
