# Record 002: orchestrator checkpoint, ownership inspection, and discrepancies

Author: orchestrator (main session rooted at `/home/namkhanh/ScholarChain`), 2026-11-12.
This record is evidence assembly, not a human decision and not an acceptance.

## 1. Checkpoint of the active checkout (read-only)

| Check | Observed |
|---|---|
| `pwd` | `/home/namkhanh/ScholarChain` |
| Branch | `main` (ahead of `origin/main` by 18) |
| HEAD | `6b192f91823380091b80ccedae7764df4816d1ce` (phase-05 held-out evaluation commit) |
| Working tree | Not clean: 12 tracked files modified (Phase 5 work in progress) and untracked Phase 4/5 evidence; nothing staged |
| `git rev-parse --verify 6a4182d9…^{commit}` | `6a4182d921fed1d625607a66621ff443b14a51db` (exists) |
| `git rev-parse --verify 234cc8cc…^{commit}` | `234cc8ccafaa29a6a35791bcc91c0465b687d8df` (exists) |
| Ancestry | `6a4182d9` is an ancestor of `234cc8cc`; `234cc8cc` is an ancestor of HEAD, 18 commits behind it |

The active checkout is Phase 5 work in progress, so it was **not** used as the Phase 7 baseline.
The detailed Phase 5 path inventory is kept out of this record as the order requires.

## 2. Phase 7 isolation

- No existing Phase 7 checkout or branch existed. `refs/heads/phase-07-storage-local` did not
  exist and `/home/namkhanh/ScholarChain-phase07-storage` did not exist before creation.
- Created with
  `git worktree add -b phase-07-storage-local "$HOME/ScholarChain-phase07-storage" 234cc8ccafaa29a6a35791bcc91c0465b687d8df`.
- Result: worktree HEAD `234cc8ccafaa29a6a35791bcc91c0465b687d8df`, branch `phase-07-storage-local`, clean.

### Phase 5 preservation evidence

Before and after the worktree creation the orchestrator recorded, for the active checkout: HEAD,
the symbolic ref, the SHA-256 of `git status --porcelain=v1 --untracked-files=all`, the line count
of that status, the SHA-256 of `git diff` and of `git diff --cached`, the stash count, and
`refs/heads/main`. The two snapshots are byte-identical (`diff` exit 0). Values:

```text
HEAD                         6b192f91823380091b80ccedae7764df4816d1ce
symbolic ref                 refs/heads/main
status sha256                ae151e10b964d9788e67d224f42a6c36888c919910766e239cc2a4174b13515c
status lines                 862
git diff sha256              aee26768c99167e9031c1376868e8e190a50f05d3537b30054b0ba67d74963e5
git diff --cached sha256     e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855 (empty)
stash entries                0
```

No reset, stash, clean, switch, stage, commit, or cherry-pick ran in the active checkout. The only
repository-level changes are the new branch ref and the worktree administrative entry.

### Other worktrees observed (read-only, not touched)

- `/home/namkhanh/scholarchain-e2-c4-32b660f`: detached at `32b660f`, the Phase 5 evaluation worktree.
- `/home/namkhanh/ScholarChain-phase06`: branch `phase-06-local-prep` at `234cc8cc`, clean at
  inspection, no commits beyond the baseline. It appeared during this session (directory time
  2026-11-12 21:34 -0600). It is a parallel Phase 6 preparation checkout. Phase 7 must not edit it,
  and nothing in it is a published Phase 6 contract.

## 3. Official assignment

- Path: `/home/namkhanh/cs441-reference/course-project/README.md`
- Repository commit: `a139f4a5bbd1a4b434bc017454526fd2482836a4`
  ("changed the research question and updated some requirements", 2026-09-14)
- README SHA-256: `6a0eddaddbb91435198ec868699ca99aec22ae8ee5ff515b6f7b34f18e362695`
  (3,289 lines, 160,436 bytes). Read in full by the orchestrator.
- Relevant sections: Phase 7 (lines 1350-1432), Phase 8 (1434-1482), Research graph model (640-668),
  Core data model (552-638), Detailed Spark output layout (2247-2293), S3 Vectors design (2295-2326),
  Configuration (2629-2682), Security (2706-2739), Cleanup (3136-3152), Required test inventory (3088-3109).
- This is the newest professor-provided material available locally. No `AGENTS.md` exists in the
  repository or the baseline.

## 4. Constitution and roles at the baseline

- `CLAUDE.md`, `docs/agents.md`, `.claude/agents/{storage,test,domain,build}-engineer.md` and
  `code-reviewer.md` were read at `234cc8cc`.
- Diff of the constitution between the baseline and active HEAD:
  `.claude/agents/hadoop-engineer.md` (1 line) and `docs/agents.md` (+6 lines), from commit
  `4255f3b` (the ratified 95a/95b entity-resolution ownership refinement). `.claude/hooks/**` and
  `.claude/settings.json` are identical. The refinement does not change storage, test, build,
  domain, or reviewer ownership. **A session started in the Phase 7 worktree loads the baseline
  constitution, which lacks that refinement.** Phase 7A work must not touch entity-resolution
  scoring, clustering, or resolution semantics, so the gap does not affect it; the human should
  still know the worktree's constitution is one ratified refinement behind `main`.
- `storage-engineer` owns `modules/storage/**`; its laws require idempotent loads with provenance,
  parameterized bounded graph queries, conditional audit writes, and no resource names in adapters.
  Its `aws-docs` MCP tools are fenced by the disabled server, so it cannot fetch documentation:
  record 003 supplies it.

## 5. Baseline published contracts relevant to storage (at 234cc8cc)

- `modules/storage`: empty skeleton (`.gitkeep` only). Project `storage`, Scala 3, `dependsOn(core)`,
  with the `upickle` and `typesafe config` dependencies inherited from `core`. No AWS SDK is in the
  ledger, and none is needed for local ports and fakes.
- `modules/core` (domain-engineer) already publishes what storage must reuse:
  - Stable IDs in `domain/StableIds.scala`: `coauthorEdgeId(a, b, window, policyVersion)` (`ce1`,
    requires `a < b` under unsigned UTF-8), `graphEdgeId(edgeClass, from, to, policyVersion, sourceEvidence)`
    (`ge1`; undirected classes need canonical order), `sourceEvidenceDigest` (`sev1`),
    `datasetSnapshotNodeId` (`dss1`), `chunkId(entityId, sourceVersion, documentType, ordinal, textHash)` (`chk1`),
    `evidenceId` (`ev1`), `evidenceBundleId` (`evb1`), and the work, researcher, venue, institution
    and topic ID constructors.
  - Records: `Provenance`, `WorkRecord`, `AuthorMention`, `CanonicalResearcher`, `AuthorshipRecord`,
    `PublicationTeam`, `CoauthorPairCandidate`, `CoauthorEdge` (has `edgeId`, ordered endpoints,
    window, `jointPublicationCount`, first and last year, `representativeWorkIds`,
    `supportingWorksPointer`, `minIdentityConfidence`, `policyVersion`, `provenance`),
    `ResearcherMetrics`, `GraphNode`, `GraphEdge`, `EvidenceItem`, `EvidenceBundle`.
  - Enums: `NodeClass` (Researcher, AuthorMention, Work, Venue, Institution, Topic, TextChunk,
    DatasetSnapshot) and `EdgeClass` (the eight required classes; only COAUTHORED_WITH undirected).
  - J09 export contract `domain/GraphExport.scala`: tables `authorships`, `pairs`, `teams`, `works`,
    partitioned by `year`, with `GraphExportManifest`. The Spark-side reader
    `modules/spark/.../GraphExportReader.scala` belongs to spark-engineer; storage must not depend on it.
  - Configuration `config/ConfigModel.scala`: `StorageConfig(rawBucket, curatedBucket, graphBucket,
    ragBucket, dynamoDb)`, `DynamoDbConfig(researcherMetricsTable, coauthorEdgeTable, evidenceTable)`,
    `NeptuneConfig(endpoint, port, iamAuthEnabled, queryTimeoutMs)`,
    `S3VectorsConfig(vectorBucket, indexes)` with the five required index names.
- Build: the `check` alias is
  `;checkJdk;checkVersionMirrors;scalafmtCheckAll;scalafmtSbtCheck;checkScalaBoundary;Test/compile;markTestRun`.
  Independent tests under `tests/adversarial/hadoop` reach the hadoop Test classpath through
  `Test / unmanagedSourceDirectories` in `build.sbt`. **No such wiring exists for storage**, and
  `contractTests` depends on `core` only. Independent storage tests by test-engineer therefore need
  a build-engineer structural change first.
- Phase 6 and Phase 8 interfaces: **not yet published** (no commits on `phase-06-local-prep`, no
  Phase 8 checkout, no Phase 6 graph/metric/semantic export contract in core).

## 6. Discrepancies between local sources and the work order

| # | Discrepancy | Handling |
|---|---|---|
| D1 | The work order's DynamoDB tables (RunLedger, EntityLinkCache, QuerySession, EvidenceBundle, ArtifactRegistry) differ from the published `DynamoDbConfig` (researcherMetricsTable, coauthorEdgeTable, evidenceTable). | Shared configuration contract belongs to domain-engineer. Storage defines a storage-local logical table-name port, injected by the caller, holding no real names. An owner-specific request to domain-engineer is prepared, not executed (D9). |
| D2 | The work order requires reports and logs zones; `StorageConfig` has raw, curated, graph and rag buckets only. The assignment's Phase 12 lists raw, curated, graph, RAG, artifact, log and report buckets or prefixes. | Storage models logical zones as caller-supplied (bucket, prefix) pairs. Request to domain-engineer for the shared contract. |
| D3 | The assignment says "Scala 3 everywhere"; the ratified `CLAUDE.md` makes Spark Scala 2.12 the only exception. | No storage impact: storage stays Scala 3 on `core`. |
| D4 | The work order asks for "the selected Neptune database bulk-loader format"; the assignment requires parameterized openCypher queries. | Proposed selection: openCypher CSV (`format: opencypher`) with user-provided relationship IDs, so loads and queries share one data model. Recorded as a proposal. |
| D5 | The assignment's Phase 7 gate "Neptune graph identifiers match Spark output identifiers" cannot be checked: Phase 6 has published nothing. | Fixture-only; listed in the dependency matrix as pending. |
| D6 | Assignment Phase 8 splits work: storage-engineer owns the embedding work queue, vector write batches, S3 text storage and unchanged-text skipping; rag-engineer owns rendering templates, chunking and embedding-model versioning. | The Phase 8 contract from Phase 7A is a storage-side proposal; rag-engineer acceptance is a pending gate. |
| D7 | The assignment says S3 Vectors metadata supports filters "when permitted by service limits". Current documentation (record 003) shows index-mode differences (CLASSIC vs ENHANCED) by bucket creation date. | The vector contract records the index-mode dependency; `$startsWith` is not used unless ENHANCED is confirmed. |
| D8 | The work order allows a parallel Phase 6. A Phase 6 worktree now exists on the same baseline. | Read-only; any core change made in Phase 7 would conflict with Phase 6 edits to the same files. |
| D9 | Shared core changes are routed to domain-engineer and must pass both variants. | Recommended: no core change in Phase 7A. Storage-local types cover the slice; core requests wait for a human decision coordinated with Phase 6. |
| D10 | The work order requires independent test-engineer tests; no build wiring lets `tests/**` reach the storage Test classpath. | Structural build-engineer order (mirrors the hadoop precedent) before test-engineer runs. |
| D11 | The work order requires current AWS documentation; the `aws-docs` MCP server is disabled. | Orchestrator captured public documentation with WebFetch (record 003). MCP stays disabled. |
| D12 | A session started in the Phase 7 worktree loads the baseline constitution (one ratified refinement behind `main`). | Reported to the human; no constitutional change made. |
| D13 | A parallel Phase 8 worktree appeared during this session: `/home/namkhanh/ScholarChain-phase08-embedding`, branch `phase-08-embedding-local`, baseline `234cc8cc`, only untracked `docs/agent-runs/phase-08/` at inspection. Its planned order (its record 002, section 4.2) has storage-engineer write `modules/storage/**`, package `scholarchain.storage.embedding`, including a fake vector sink with dimension, finiteness, cosine non-zero, metadata size and key/text-collision validation, and its section 4.1 has build-engineer edit `build.sbt` (the `rag` project). Phase 7A S2 item 2 also specifies S3 Vectors validation in `modules/storage`. | Same owner on two branches, so no ownership violation, but duplicated vector-validation logic and merge risk in `modules/storage` and `build.sbt`. Phase 7A keeps its code in distinct packages (`scholarchain.storage.{common,s3,dynamodb,neptune,vectors,replay}`), never `scholarchain.storage.embedding`, and must not read or copy the Phase 8 worktree's code. **Human decision needed** on which branch owns the canonical S3 Vectors index contract and validation before the two branches merge; until then Phase 8 rows in `HANDOFFS.md` record the overlap as an open coordination item. |

## 7. Baseline health

The orchestrator ran `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` in the Phase 7
worktree before any Phase 7 edit, so a baseline failure cannot be counted as a Phase 7 result.
Output: `gates/baseline-check/check.out.txt`; exit status: `gates/baseline-check/check.exit`.
The result is appended in section 8 once observed.

## 8. Baseline check result

Observed by the orchestrator on 2026-11-12:

- Command (from the worktree root):
  `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`, wrapped in `time`.
- Exit status: `exit=0` (`gates/baseline-check/check.exit`).
- Duration: `real 43m39.045s`. The final sbt step reported `[success] Total time: 2038 s`.
- Output: `gates/baseline-check/check.out.txt`, SHA-256
  `31426598b3dc92c825ded008aab7705b6d38d0fb19ca1d6dd23e9cdf53a22144`.
- 6,463 ScalaTest result lines (`[info] - …`), and no `*** FAILED ***` or `[error]` line.
  The log prints no ScalaTest aggregate summary line, so 6,463 is a count of result lines, not a
  reported total.
- `markTestRun` wrote `.claude/.last-test-run` in the worktree (22:20, git-ignored).
- `git status --short` in the worktree afterwards: only `?? docs/agent-runs/phase-07/`.

The baseline at `234cc8cc` passes `sbt check` in this worktree. The storage module had no tests at
the baseline, so this result says nothing about Phase 7 work.

## 9. Phase 5 preservation, final re-check

After the baseline run the orchestrator repeated the section 2 snapshot of the active checkout.
HEAD, symbolic ref, `refs/heads/main`, `git diff` SHA-256 (`aee26768…`), `git diff --cached`
(empty) and stash count (0) are unchanged. The untracked-inclusive status changed from 862 to 870
lines (SHA-256 now `d12afa88fd279722febbcc0a69b9b13475b9261a321ad42c38c8c1faf2ada12d`). The new
paths are in Phase 5 areas with modification times from 21:35 to 21:49 -0600, which is concurrent
Phase 5 work managed separately. This session wrote nothing in that checkout: its only writes were
in this worktree and in the user's Claude memory directory. Conclusion: no tracked, staged, or
branch state in the Phase 5 checkout changed, and this session made no change there.
