# Record 032: P8-L1 acceptance and commit package (PROPOSAL)

Author: orchestrator, 2026-11-13. This record proposes acceptance of **LOCAL PREPARATION ONLY**.
It does not record human acceptance and does not authorize staging, committing, pushing or merging.
Nothing has been staged or committed. Full Phase 8 remains OPEN.

## 1. Snapshot covered by tests and review

Worktree `/home/namkhanh/ScholarChain-phase08-embedding`, branch `phase-08-embedding-local`,
HEAD `234cc8ccafaa29a6a35791bcc91c0465b687d8df` (baseline; unchanged), uncommitted changes as
inventoried in record 034.

| Evidence | Covers | Observed by orchestrator |
|---|---|---|
| Final integrated `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` (record 027) | All Scala, resources, build at check start 07:03:44 CST | exit 0; 0 `*** FAILED ***`; contractTests 912, core 1737, core212 1737, entityResolution 0, hadoop 1980, rag 217, services 0, sparkAnalytics 97, storage 64, all Passed; `checkScalaBoundary` clean; marker written by `markTestRun` 07:35:20.674 |
| Final-code Runs A-D (record 026) | Same bytes | all frozen counts and invariants match |
| code-reviewer CR3 APPROVE (record 025) | Implementation as of R2/S2 (reviewed in CR2, record 020) plus N1 docs and T2 tests | verdict stored |
| code-reviewer CR4 APPROVE (record 033) | The two documents changed after CR3 | verdict stored; CR3 APPROVE confirmed still standing |

Byte identity of the covered snapshot (all re-computed now):

| Item | SHA-256 |
|---|---|
| Sorted concatenation of the 57 P8-L1 `*.scala` files (storage, rag, adversarial) | `4111fee16991358efd50639b749793e07f7235469ce3e094828477daa886acde` (same as at the final check, record 028) |
| `git diff build.sbt` | `021ccd050c50dfbe99c78e14540823868606101fd6359dbd51111b0e3ffc3bec` (unchanged since P8-B1) |
| `provider-config.example.conf` | `4a6420dfd49ce795898a6fc752455801eb6f5bdd1358fc6153eac312ae672eac` |
| `p8-l1-fixture-v1.json` | `9eb9f3816e7e93781b8a42540f1f0786591f4edd2e93e89c6fc9ab5063d8b4e2` |
| Per-file hashes | record 034 |

### Changes after the final check and CR3, and their effect

| Change | Files | Effect on check / review |
|---|---|---|
| P8-S4 promotion-blocker section and F-B wording (record 030) | `modules/storage/EMBEDDING-LOCAL.md` | Documentation only; no test or code reads it (grep: references only in comments); not a gate source path. Reviewed by CR4 (APPROVE). Does not invalidate either result |
| P8-R3 v1 freeze and envelope-table precision (record 029) | `prompts/embedding/semantic-context-v1.md` | Same as above. Does not invalidate either result |
| Evidence records 029-035 and the record 011 annotation | `docs/agent-runs/phase-08/**` | Evidence only |

No Scala, test, resource or build file changed after the final check started (`find -newer` on the
marker: 0 non-`.md` files; the Scala concatenation hash is unchanged). The full build was therefore
not repeated.

## 2. Run A-D expected versus observed (final code, record 026)

| Count | A exp/obs | B exp/obs | C exp/obs | D exp/obs |
|---|---|---|---|---|
| input units | 6/6 | 6/6 | 6/6 | 6/6 |
| unique units | 5/5 | 5/5 | 5/5 | 5/5 |
| duplicate inputs | 1/1 | 1/1 | 1/1 | 1/1 |
| already current | 0/0 | 5/5 | 1/1 | 4/4 |
| embedding calls | 5/5 | 0/0 | 4/4 | 1/1 |
| vectors written | 5/5 | 0/0 | 4/4 | 0/0 |
| rejected | 0/0 | 0/0 | 0/0 | 1/1 (dimension-mismatch, permanent, 1 attempt) |
| generations created | 5/5 | 0/0 | 4/4 | 1/1 |
| selected generation changed | 5/5 | 0/0 | 4/4 | 0/0 |
| exit | 0/0 | 0/0 | 0/0 | non-zero/2 |

Generations on disk 5, 5, 9, 10. Query after C: config A refused `fingerprint-mismatch` (exit 3);
config C unit 1 top-1 (exit 0). Query after D: config C unit 1 top-1; config D refused.

## 3. Semantic-context version decision

Decision: **freeze the repaired format as `semantic-context-v1`** (record 029).

Basis: no earlier byte sequence was published or accepted as v1 — `git grep semantic-context-v1`
over every local branch, remote-tracking ref and tag: no match; `git log --all -S
semantic-context`: no commit; no acceptance record names it; Phase 7 records use
`semantic-context` only as an S3 zone name; Phase 6 and the course README define no such format.
The only earlier bytes are uncommitted pre-repair outputs in `runs/abcd-20261113/` (annotated in
record 011). Affected consumers: none exist.

v1 binding set (all SHA-256, current bytes):

| Element | SHA-256 / value |
|---|---|
| `prompts/embedding/semantic-context-v1.md` (frozen definition) | `3cc4485da6107a5863c88bf130ea0886804396b5039b320e6695ec7208c4459c` |
| `modules/rag/src/main/scala/scholarchain/rag/embedding/SemanticContextV1.scala` | `0be5ef97f3799ccd395b2bc38c02981a072b4cc1ad991cabbd33f809e81ea18e` |
| `modules/rag/src/main/scala/scholarchain/rag/embedding/package.scala` (label constants) | `2dcd57d7cf53b39877f9fe387d3cf00672fa4704f6e3dc512879a93a43b87e51` |
| `modules/rag/src/main/scala/scholarchain/rag/embedding/FakeEmbedder.scala` (provider name) | `269ddf6e09040060550649e1df9125ba7fb66e722288b5d3251bc6c2d14f2698` |
| `modules/storage/src/main/scala/scholarchain/storage/embedding/LocalDocumentStore.scala` (pointer label) | `8c42a2d73de527e93040fb413c2e4cdf9910de3bb1a0105e906ea755bb7a64d3` |
| `modules/storage/src/main/scala/scholarchain/storage/embedding/EmbeddingModel.scala` (`EmbeddingFingerprint.id`, `DistanceMetric.wire`) | `739b418989e2c9a0b14543ca5d5c36174edffd40870cae62a59c1ce112e4aa7a` |
| JSON writer | `upickle`/`ujson` `4.4.1` (`project/versions.properties` line 22, unchanged from baseline) |

Known gap (CR4 LOW): no golden-bytes test pins the rendered v1 bytes. Recorded as a follow-up
required before any consumer relies on byte-exact v1. Any change to the binding set, or a
re-format of these files, needs a re-freeze decision or `semantic-context-v2`.

## 4. Local limitations retained as promotion blockers

Documented in `modules/storage/EMBEDDING-LOCAL.md` "Promotion blockers" (lines 358-386), pinned by
tests, unchanged in behaviour:

| # | Limitation | Required before real integration | Pinning test |
|---|---|---|---|
| PB1 | Metadata-only changes (sourcePointer, provenance, ID lists, timeWindow) are treated as already current; stored metadata stays stale | A defined metadata update/invalidation policy covering filterable metadata and provenance (storage-engineer with domain-engineer; `chk1` is a core contract) | `ReviewRepairsSpec` "F2 pinned limitation" |
| PB2 | One permanent provider failure rejects every unit in its batch (1 attempt each) | An accepted failure-isolation policy (per-unit isolation or batch splitting) preserving attempt accounting | `ReviewRepairsSpec` "F3 pinned decision" |
| PB3 | Commit without the selection swap (crash between writes) can leave never-selected chunks in a target generation | Consideration for the real adapter's transaction design | none (documented only) |
| PB4 | No golden-bytes test for `semantic-context-v1` | Golden test before a consumer relies on byte-exact v1 | none |

## 5. Proposed commit scope and exclusions

Inventory: record 034 (`034-commit-inventory.tsv`, columns category, path, status, owner, purpose,
bytes, sha256). Reconciled against `git status --porcelain=v1 --untracked-files=all`: 255 entries,
all classified, 0 unmatched, 0 deleted paths; 1 tracked modification (`build.sbt`), 254 untracked
additions; plus this record, 034 and 035 (which cannot list their own hashes) = **258 paths**.

| Category | Paths | Owner |
|---|---|---|
| implementation | 21 (`build.sbt` M; 11 storage; 9 rag) | build-engineer, storage-engineer, rag-engineer |
| tests | 37 (12 storage module-local; 8 rag module-local; 17 independent adversarial) | storage-engineer, rag-engineer, test-engineer |
| configuration example | 1 (`provider-config.example.conf`) | rag-engineer |
| fixture | 1 (`p8-l1-fixture-v1.json`) | rag-engineer |
| documentation | 2 (`EMBEDDING-LOCAL.md`, `EMBEDDING-RAG-LOCAL.md`) | storage-engineer, rag-engineer |
| policy documentation | 6 (`prompts/embedding/*.md`) | rag-engineer |
| phase evidence | 187 + 3 package files (`docs/agent-runs/phase-08/p8-l1/**`) | orchestrator-assembled, human-owned |

Size: 14,245,587 bytes in the inventoried files; two uncompressed logs dominate
(`gates/baseline-check/check.out.txt` 5,250,482 bytes from the earlier session, and
`gates/B1/check.out.txt` 5,247,599 bytes). Option for the human: replace both with deterministic
`gzip -n -9` copies (their original SHA-256 values are recorded in records 001 and 006) before
staging; not done, because records 001 and 006 cite the uncompressed paths.

Explicit exclusions (not staged; verified ignored or outside the worktree):

- `.claude/.last-test-run` (generated marker; ignored).
- All build output: `target/` (incl. `target/p8l1-gates/**` raw gate outputs and
  `target/p8l1-runs/**` runtime state of Runs A-D), `modules/*/target/` (incl.
  `modules/rag/target/p8-embedding-test-tmp/`), `project/target/`, `project/project/`,
  `tests/contracts/target/`, `.variants/` (all ignored).
- `/tmp/p8t1-*` (outside the worktree; record 031) and the session scratchpad.
- Credentials: none exist. The only secret-shaped strings in proposed files are deliberate fake
  test values (`AKIAABCDEFGHIJKLMNOP`, a bare PEM header) and regex patterns used to prove the
  provider loader refuses secrets; record 031 names patterns it searched for.
- Unrelated work: none. No path under `modules/core`, `project/`, `.claude/`, `CLAUDE.md`,
  `docs/agents.md`, other phases, or other worktrees.

Notes for the human: `docs/agent-runs/phase-08/p8-l1/runs/*/run-abcd.sh` are evidence copies of
the orchestrator's runner script, not approved `scripts/**` (infra-engineer). A push to a host with
secret scanning may flag the fake `AKIA...` test value.

## 6. Proposed acceptance statement (for the human to adopt, edit or reject)

> P8-L1 is accepted as **local preparation only** at the snapshot identified in record 032
> section 1 (Scala concatenation `4111fee1...acde`, `build.sbt` diff `021ccd05...3bec`, inventory
> record 034). It is not an acceptance of Phase 8 and not an accepted integration contract.
>
> **Independently checked by the orchestrator** (commands run and outputs inspected): the final
> integrated `sbt check` exit 0 with every project Passed and the marker written (record 027);
> storage/test 64/64 and rag/test 217/217 from gate logs; Runs A-D on the final code matching every
> frozen record 002 count and invariant (record 026); byte identity of the reviewed and checked
> snapshot (record 032 section 1); isolation of the worktree (record 003); absence of any earlier
> published semantic-context v1 (record 029); `/tmp/p8t1-*` inventory (record 031).
>
> **Reported by agents, not independently re-derived**: code-reviewer verdicts (records 013, 020,
> 025, 033; final APPROVE), owner reports of design rationale and per-suite counts (records 006,
> 008, 010, 016, 017, 023, 027), the 5,000-unit local load test numbers, and the claim that the
> earlier hadoop failures were load-induced (supported by B1, T1, R2 and T2 passing).
>
> **NOT RUN**: any real provider call (Bedrock or Voyage), any AWS operation (S3, S3 Vectors,
> DynamoDB, SQS, RunLedger), real-data ingestion, Phase 6/7 integration, the course's bounded AWS
> ingestion, and any spending. Bedrock quota remains UNVERIFIED.
>
> Accepted with promotion blockers PB1-PB4 (section 4) and dependencies D1-D9 (record 019) open.

## 7. Proposed commit message (not executed)

```text
phase-08: add P8-L1 local embedding preparation (queue, dedup, model rebuild)

Local preparation only; not an accepted integration contract. Full Phase 8 remains open.

- storage: scholarchain.storage.embedding local seam: durable manifest queue with retries and
  resume, local:// document store with hash verification, fake vector sink with validation,
  per-fingerprint generations with completeness/compatibility checks and atomic selection,
  query fingerprint refusal, LOCAL-ONLY RunLedger-compatible event log, ingestion report.
- rag: scholarchain.rag.embedding render-v1, chunk-v1, deterministic fake-sha256-v1 embedder
  with fault injection, frozen fixture p8-l1-fixture-v1, configurations A/C/D, local entry
  point, semantic-context-v1 (frozen), credential-free provider example (fake default;
  bedrock/voyage non-executable placeholders; execution disabled; quota UNVERIFIED).
- tests: storage 64, rag 70 module-local; 147 independent adversarial tests under
  tests/adversarial/embedding (wired into rag's Test classpath via build.sbt).
- evidence: docs/agent-runs/phase-08/p8-l1 records 000-035, gate outputs, Runs A-D.

Final sbt check exit 0 (rag 217, storage 64, all projects passed); Runs A-D match the frozen
expectations; code-reviewer APPROVE. NOT RUN: real providers, AWS, real data, spending.
Promotion blockers PB1-PB4 and dependencies D1-D9 remain open.

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
```

## 8. Proposed staging and verification (not executed)

Literal-path staging commands: record 035 (`035-staging-commands.txt`), 258 paths in 7 groups.
Before staging, a human (or an authorized operator) should run, from the worktree root:

```bash
git rev-parse --abbrev-ref HEAD            # expect phase-08-embedding-local
git rev-parse HEAD                         # expect 234cc8ccafaa29a6a35791bcc91c0465b687d8df
git diff --cached --name-only | wc -l      # expect 0
tail -n +2 docs/agent-runs/phase-08/p8-l1/034-commit-inventory.tsv | awk -F'\t' '{print $7"  "$2}' | sha256sum -c --quiet
```

After staging: `git diff --cached --name-only | wc -l` = 258 and
`git diff --cached --name-only -- .claude target '*/target' | wc -l` = 0. Commit only with the
human's explicit approval of this exact path list; do not push or merge.

## 9. Acceptance blockers

None technical: every gate in scope passed and the final review approves. Required human
decisions: (1) adopt, edit or reject the acceptance statement; (2) approve or decline the commit
and its exact path list (optionally the two-log compression); (3) approve or decline the bounded
`/tmp/p8t1-*` cleanup (record 031). Non-blocking follow-ups: CR3 F-A (hygiene test false-fail when
`JAVA_TOOL_OPTIONS` is set), CR4 INFO wording, D8 (`requiredTestProjects`), PB1-PB4.
