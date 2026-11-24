# Record 001: P9-L1 preflight, baseline decision and checkpoint (orchestrator)

Author: orchestrator (main session), 2026-11-13. Evidence only. Not a human decision, not an
acceptance. Every fact below was observed with read-only commands in this session unless it is
marked as a decision.

## 1. Session and checkout facts (observed)

Session rooted at `/home/namkhanh/ScholarChain` (the Phase 5 checkout). Read-only preflight:

| Item | Observed |
|---|---|
| `pwd`, `git rev-parse --show-toplevel` | `/home/namkhanh/ScholarChain` |
| Branch / HEAD | `main` / `f8dc8b4cda26bdba4980e14c9e7bae982a1ba704` |
| `git status --porcelain=v1 --untracked-files=all` | 803 entries: 7 modified (`.gitignore`, `datasets/README.md`, `datasets/sampling-policy/openalex-venue-year-v1.json`, `datasets/tests/test_cli_and_offline.py`, 3 files under `modules/entity-resolution/policy/`), the rest untracked Phase 4/5 evidence and datasets redaction files |
| `git diff --stat` | 7 files, 402 insertions, 152 deletions |
| `git diff --cached --stat` | empty |
| `origin/main` | `234cc8ccafaa29a6a35791bcc91c0465b687d8df` |
| Commits `234cc8c..main` | 31 (local, unpushed Phase 5 work) |

Worktrees (`git worktree list --porcelain`, before this order):

| Path | Branch | HEAD | Uncommitted paths (top level, count) |
|---|---|---|---|
| `/home/namkhanh/ScholarChain` | `main` | `f8dc8b4` | 803 entries (Phase 5) |
| `/home/namkhanh/ScholarChain-phase06` | `phase-06-local-prep` | `234cc8c` | `.scalafmt.conf` 1, `build.sbt` 1, `docs/agent-runs/phase-06` 31, `modules/spark` 27, `tests` 6 |
| `/home/namkhanh/ScholarChain-phase07-storage` | `phase-07-storage-local` | `234cc8c` at the first listing; `e0fb89f` when re-read later in this session (commit made 09:56:05 -0600 by the Phase 7 session, see §4) | 0 entries at the re-read |
| `/home/namkhanh/ScholarChain-phase08-embedding` | `phase-08-embedding-local` | `234cc8c` | `build.sbt` 1, `docs/agent-runs/phase-08` 196, `modules/rag` 20, `modules/storage` 24, `prompts` 6, `tests` 24 |
| `/home/namkhanh/scholarchain-e2-c4-32b660f` | detached | `32b660f` | preserved Phase 5 C4 worktree, not inspected |

No Phase 9 checkout, branch or record existed: no `~/ScholarChain-phase09*` path, no
`refs/heads/phase-09-*`, and `git log --all -- 'docs/agent-runs/phase-09*'` was empty.

## 2. Historical anchors (observed)

| Anchor | Object | Commit | Ancestor of `main` |
|---|---|---|---|
| Phase 4 local acceptance `6a4182d921fed1d625607a66621ff443b14a51db` | commit | 2026-11-08 08:18:56 -0600 "phase-04: add integrated Phase 4 report and local closure work" | yes |
| Report addendum `234cc8ccafaa29a6a35791bcc91c0465b687d8df` | commit, parent `6a4182d` | 2026-11-08 09:43:26 -0600 "docs: clarify Phase 4 report attribution" | yes; equals `origin/main` |

## 3. Official assignment (observed)

- Path `~/cs441-reference/course-project/README.md`; repository HEAD
  `a139f4a5bbd1a4b434bc017454526fd2482836a4` (2026-09-14 17:45:00 -0500), clean status.
- SHA-256 `6a0eddaddbb91435198ec868699ca99aec22ae8ee5ff515b6f7b34f18e362695`, 3289 lines.
- This is the same revision `docs/agents.md` transcribes (commit a139f4a).

Requirement sources (line numbers in that file):

| Topic | Lines |
|---|---|
| Central problem and the three research questions (RQ1 31, RQ2 35, RQ3 39) and required answer contents | 21-64 |
| Required quantities `P_r C_r T_r A_r M_r W_r`, edge fields, `d(u,v)`, components, communities, bridge measures, time-awareness | 66-102 |
| Core data model (`EvidenceItem`, `ResearcherMetrics`, `AnswerClaim`, ...) | 552-638 |
| Graph model and provenance | 640-668 |
| Phase procedure (fresh session per phase, owner subagent, reviewer read-only, human ratification, record location) and report fields | 759-798 |
| Benchmark minimum (30 questions) | 465 |
| **Phase 9 work order, controls and gate** | **1484-1574** |
| S3 Vectors indexes and "never from vector similarity" rule | 2295-2326 |
| Runtime workflow graph; deterministic services are authoritative | 2350-2386 |
| REST contract `POST /v1/query`, `GET /v1/evidence`, `GET /v1/explain`, error model | 2388-2578 |
| Example evidence-backed workflow and placeholder-labelling rule | 2580-2627 |
| Observability (trace ID, claim status counts, bundle size, abstention rate) | 2684-2702 |
| Prompt injection as a runtime threat | 1689, 2710 |

Phase 9 gate (lines 1566-1574), verbatim:

```text
- User text cannot become arbitrary database code.
- Ambiguous researcher names do not silently resolve to one identity.
- Every numerical and path claim has evidence IDs.
- Unsupported claims are removed, weakened, or explicitly labeled.
- Prompt injection tests pass.
- Deterministic graph retrieval and semantic retrieval are evaluated separately.
- Code review returns APPROVE.
```

The three research questions, verbatim (lines 31, 35, 39):

```text
RQ1: Which researchers have the broadest collaboration networks and which researchers publish papers with the largest author teams?
RQ2: How connected are researchers through their coauthors?
RQ3: Which researchers connect otherwise separate collaboration communities?
```

Review and acceptance procedure (lines 763-777): owner subagent works, test/review agents when
required, findings routed to the owner and never fixed by the reviewer, rerun until the gate
passes, human ratifies, human commits. This order forbids commits and the recording of human
acceptance; P9-L1 therefore ends at "ready for human acceptance review".

## 4. Other phases (observed, read-only)

- **Phase 5:** record `docs/agent-runs/phase-05/phase-5a/875-return-to-human-order-805.md` (in the
  main checkout) states BLOCK_PUSH on one path (`datasets/sampling-policy/openalex-venue-year-v1.json`
  in local commit `c31f9bc`) and open human decisions. OPEN/BLOCK_PUSH is confirmed. Nothing was
  changed. No held-out label, return file, gold file or evaluation example was opened.
- **Phase 6** (`~/ScholarChain-phase06`, uncommitted on `234cc8c`): local prep done, real
  integration NOT RUN, blocked on D0-D2 (record `local-prep-01/14`, ledger corrected in record 22).
  No metric, community or path export contract is published; core `researcher-metrics-v1` is the
  only published metric record.
- **Phase 7A** (`~/ScholarChain-phase07-storage`): human accepted LOCAL Phase 7A (record
  `phase-7a/031`) and authorized one local commit; branch tip
  `e0fb89f71a22ee55f487a171bea2d64b4f332aff` (parent `234cc8c`, 2026-11-13 09:56:05 -0600) touches
  `build.sbt`, `modules/storage/**` (packages `common`, `dynamodb`, `neptune`, `replay`, `s3`,
  `vectors`), `tests/adversarial/storage/**` and Phase 7 records. Not merged or pushed. D-1..D-6 and
  record 029 amendments are NOT approved. Its `modules/storage/HANDOFFS.md` rows P6-6 (metrics,
  communities, paths: "not consumed") and P8-1..P8-12 (vector text, keys, metadata: PROPOSAL)
  are relevant to Phase 9.
- **Phase 8** (`~/ScholarChain-phase08-embedding`, uncommitted on `234cc8c`): record 028 hands off
  the P8-L1 local slice "for human acceptance"; record 032 proposes acceptance; record 036 (human
  order, 2026-11-13) says "Do not execute record 035. Acceptance and the proposed 258-path commit
  are pending" PB3/PB4 repairs; records 037-039 (latest, 09:49 CST) are in-flight work orders,
  including P8-R4 which may change `semantic-context-v1` documentation and adds goldens.
  **Status: reviewed (CR3 APPROVE on an earlier snapshot), NOT accepted, NOT committed, under
  active repair.**

## 5. Phase 8 / Phase 9 boundary (observed)

Both phases' RAG work is owned by `rag-engineer` (`modules/rag/**`, `prompts/**`), in different
worktrees. Exact Phase 8 paths (uncommitted):

- `modules/rag/EMBEDDING-RAG-LOCAL.md`
- `modules/rag/src/{main,test}/scala/scholarchain/rag/embedding/**` (`ChunkV1`, `FakeEmbedder`,
  `FixtureV1`, `LocalEmbeddingMain`, `ModelConfigurations`, `ProviderConfig`, `RenderV1`,
  `SemanticContextV1`, `package`)
- `modules/rag/src/main/resources/embedding/**`
- `prompts/embedding/**` (including `semantic-context-v1.md`, whose "Rules for the consumer" a
  synthesis prompt must include)
- `build.sbt` `rag` block (+11/-1, build-engineer), `modules/storage/.../storage/embedding/**`
  (storage-engineer, `LocalVectorQuery.query`, `QueryHit`, `QueryError`)

Interface Phase 9 would consume: `LocalVectorQuery.query(...)` hits, then
`SemanticContextV1.build(stateDir, index, queryFingerprint, hits, bounds)` producing a bounded
`semantic-context-v1` document.

**Phase 9 boundary decision (orchestrator, within ownership):** Phase 9 writes only
`modules/rag/src/{main,test}/scala/scholarchain/rag/runtime/**`,
`modules/rag/src/{main,test}/resources/runtime/**`, `modules/rag/RUNTIME-RAG-LOCAL.md`,
`prompts/runtime/**` and `prompts/schemas/**` (the last two exist at baseline as `.gitkeep`
placeholders). It does not create or edit any `scholarchain.rag.embedding` or `prompts/embedding`
path and does not copy Phase 8 code. It consumes semantic retrieval only through a
consumer-side port in `scholarchain.rag.runtime` with an owned SYNTHETIC_FIXTURE fake; the port is
documented as a consumer seam, not a public retrieval contract, and is shaped so a later adapter
maps `semantic-context-v1` items onto it without loss (interface request IR-P8-1, record 003).

## 6. Baseline decision (orchestrator decision, recorded for human review)

**Baseline: `234cc8ccafaa29a6a35791bcc91c0465b687d8df`.** Reasons:

1. It is the agreed baseline of Phases 6, 7A and 8 (Phase 6 record 07 human decision; Phase 7A
   human acceptance "preserving baseline 234cc8c"; Phase 8 record 028) and equals `origin/main`.
2. It contains every published core contract Phase 9 reuses (§7).
3. `main` HEAD `f8dc8b4` carries 31 unpushed Phase 5 commits under BLOCK_PUSH and is not an
   accepted phase snapshot; Phase 6 and Phase 8 snapshots are uncommitted and unaccepted.
4. `e0fb89f` (Phase 7A) is accepted for local work only and unmerged. Building on it is a merge
   decision the human has not made. Phase 9 does not need it for the local slice (its storage
   reads go through owned fakes); it is recorded as an available later contract (record 003, D-P7).

Missing later contracts at this baseline: Phase 5 resolution outputs (`researcher-v1`,
`researcher-membership-v1`, match decisions under an accepted policy), Phase 6 metric/community/path
exports, Phase 7 read ports (in `e0fb89f`, unmerged), Phase 8 `semantic-context-v1` and query entry
(uncommitted, under repair), any provider configuration. Each is a row in record 003.

## 7. Published contracts reused (observed at `234cc8c`, `modules/core`)

`modules/core/src/main/scala/scholarchain/domain/RuntimeRecords.scala`: `EvidenceItem`
(`evidence-v1`, `evidenceId == StableIds.evidenceId(type, subjectId, payloadRef, runId, textHash)`),
`EvidenceBundle` (`evidence-bundle-v1`, deterministic and semantic ID lists disjoint, `bundleId ==
StableIds.evidenceBundleId`), `QueryPlan` (`query-plan-v1`, no free-text query field, enum
operations, template IDs), `AnswerClaim` (`answer-claim-v1`, final status only), `ResearcherAnswer`,
`AnswerResponse` (`answer-response-v1`, `answerHash == StableIds.answerHash`, abstained answers have
no researchers and no claims).
`GraphRecords.scala`: `CoauthorEdge` (`coauthor-edge-v1`), `ResearcherMetrics`
(`researcher-metrics-v1`). `WireEnums.scala`: `EvidenceType` (TEXT_CHUNK, METRIC, GRAPH_PATH,
GRAPH_EDGE, WORK_RECORD, SEMANTIC_SUMMARY, IDENTITY_MATCH), `CollaborationMetric`, `QueryOperation`
(the 12 operations of the assignment line 1503 plus VENUE_FILTER), `VerificationStatus` (VERIFIED,
PARTIALLY_SUPPORTED, UNSUPPORTED, CONFLICTING). `Ids.scala`: `scr1:`/`orcid:` researcher IDs,
`ev1:`, `evb1:`, `qry-`, `run-` grammars (shape checks only).

Not in core: an audit record, a component-summary record, a community record, a path record other
than `EvidenceItem.graphPath`, an identity-candidate record. Phase 9 defines the audit record and
any runtime-internal types in `scholarchain.rag.runtime` (owned) and lists promotion to core as
domain-engineer requests (record 003, IR-D-1..3).

## 8. Build facts (observed at `234cc8c`)

`build.sbt`: `rag` = `.in(file("modules/rag")).dependsOn(core, storage).settings(scala3Project,
testedProject)` (ScalaTest from the ledger; upickle and Typesafe Config via core). `check` =
`checkJdk; checkVersionMirrors; scalafmtCheckAll; scalafmtSbtCheck; checkScalaBoundary;
Test/compile; markTestRun`; `markTestRun` executes tests of every aggregated project (rag included)
and requires a nonzero count only for `core, core212, hadoop, sparkAnalytics, contractTests`.
Module-local rag tests need no build change. JDK 17 is required:
`sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 ...`.

## 9. Isolation action taken and checkpoint

Command run (authorized by order §2, "create a separate Phase 9 worktree from an already agreed
committed baseline"):

```bash
git worktree add -b phase-09-rag-local /home/namkhanh/ScholarChain-phase09-rag 234cc8ccafaa29a6a35791bcc91c0465b687d8df
```

Observed: "HEAD is now at 234cc8c"; branch `phase-09-rag-local`; `git status` 0 entries before
these records were written. Main checkout after the command: HEAD `f8dc8b4`, 803 status entries
(unchanged). No other checkout was written. Nothing was staged, stashed, reset, cleaned or committed.

Later re-read of the main checkout (after records 000-004 were written): HEAD still `f8dc8b4`, but
806 status entries, and `git diff --stat` reported 423 insertions and 154 deletions. The change
comes from a **concurrent Phase 5 session**, not from this session: untracked records
`docs/agent-runs/phase-05/phase-5a/885..889` have mtimes from 10:01:20 to 10:06:39 -0600, and
`modules/entity-resolution/policy/candidate-features-v3.md` (10:04:58) and
`match-decision-v3-decided-at.md` (10:03:21) were modified. This session wrote only inside
`/home/namkhanh/ScholarChain-phase09-rag`. The main checkout's entry count is therefore not a
stable check, while its HEAD is.

**Checkpoint P9-L1-C0:** worktree `/home/namkhanh/ScholarChain-phase09-rag`, branch
`phase-09-rag-local`, HEAD `234cc8ccafaa29a6a35791bcc91c0465b687d8df`, uncommitted content = only
`docs/agent-runs/phase-09/p9-l1/000..005` (005 added after the CR-0 review of record 002).

## 10. Why implementation stops here in this session

`docs/agents.md` ("Writes outside the project") blocks subagents from writing outside
`CLAUDE_PROJECT_DIR`, which is fixed at session launch to `/home/namkhanh/ScholarChain`; the guard
roots Edit/Write checks on that variable. Phase 6 (record 11-12) and Phase 8 (record 006) verified
that only a session launched inside the worktree routes owner writes there; `EnterWorktree` or `cd`
does not move the hooks. Implementing from this session would either be blocked or require the
orchestrator to write `rag-engineer`'s artifacts, which the ownership rules forbid. Record 004
contains the launch instructions and the continuation order.
