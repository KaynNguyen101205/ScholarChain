# Record 028: P8-L1 local preparation slice — handoff for human acceptance

Author: orchestrator, 2026-11-13. Not a human decision and not an acceptance. **Full Phase 8
remains OPEN.** This local slice is ready for human acceptance review after owner gates and
independent review; nothing is merged, committed or pushed.

## 1. Branch, baseline, checkout and scope

- Checkout `/home/namkhanh/ScholarChain-phase08-embedding`, branch `phase-08-embedding-local`,
  baseline `234cc8ccafaa29a6a35791bcc91c0465b687d8df` (HEAD unchanged; all work uncommitted).
- Isolation verified in record 003; hook root confirmed behaviourally in record 006.
- Changed paths (all owned by the writing agent):
  - `build.sbt` — `rag` block only (+11/-1), build-engineer.
  - `modules/storage/EMBEDDING-LOCAL.md`, `modules/storage/src/{main,test}/scala/scholarchain/storage/embedding/**` — storage-engineer.
  - `modules/rag/EMBEDDING-RAG-LOCAL.md`, `modules/rag/src/{main,test}/scala/scholarchain/rag/embedding/**`, `modules/rag/src/main/resources/embedding/**`, `prompts/embedding/**` — rag-engineer.
  - `tests/adversarial/embedding/**` — test-engineer.
  - `docs/agent-runs/phase-08/**` — orchestrator evidence.
- Not touched: `modules/core`, `core212`, `project/*`, constitution, hooks, permissions, dependency
  versions, `~/ScholarChain` (Phase 5) and the Phase 6/7 worktrees (read-only inspection only).

## 2. Work completed (records 004-027)

| Order | Owner | Result |
|---|---|---|
| P8-B1 | build-engineer | rag Test wiring for `tests/adversarial/embedding` (record 006) |
| P8-S1, S2, S3 | storage-engineer | Manifest queue, document store, fake vector sink with validation, generations with atomic selection, query fingerprint check, local event log, ingestion orchestrator; review repairs (F1 HIGH fixed; F4, F7 fixed; F2, F3 documented with pinning tests; N1 doc corrections) (records 008, 017, 021) |
| P8-R1, R2 | rag-engineer | render-v1, chunk-v1, fake-sha256-v1 embedder with fault modes, frozen fixture, configurations A/C/D, entry point, semantic-context-v1, credential-free provider example; repairs (budget defect, F5, F6) (records 010, 023) |
| P8-T1, T2 | test-engineer | 13 adversarial suites + hygiene suite (158 tests); exposed the semantic-context budget defect; hygiene fixes N2, N3, N4 (records 016, 027) |
| P8-CR1, CR2, CR3 | code-reviewer | REQUEST_CHANGES, REQUEST_CHANGES, **APPROVE** (records 013, 020, 025) |

## 3. Expected versus observed Runs A-D

Frozen in record 002 before implementation; observed on the final code in record 026 (and on the
pre-repair code in record 011). All match.

| Count | A | B | C | D |
|---|---|---|---|---|
| input / unique / duplicate | 6/5/1 | 6/5/1 | 6/5/1 | 6/5/1 |
| already current | 0 | 5 | 1 | 4 |
| embedding calls | 5 | 0 | 4 | 1 |
| vectors written | 5 | 0 | 4 | 0 |
| rejected | 0 | 0 | 0 | 1 (dimension-mismatch, permanent, 1 attempt) |
| generations created / selected changed | 5/5 | 0/0 | 4/4 | 1/0 |
| exit | 0 | 0 | 0 | 2 |

Generations on disk 5, 5, 9, 10. Query after C: with A refused (`fingerprint-mismatch`, exit 3);
with C unit 1 top-1 (exit 0). Fake-contract evidence only.

## 4. Tests, gates and review

| Gate | Result |
|---|---|
| `storage/test` | 64/64 (record 017) |
| `rag/test` (owner 70 + independent 147 on rag's Test classpath) | 217/217 (record 027) |
| Final integrated `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` | exit 0, 1,885 s, completed 2026-11-13 07:35:20 CST; contractTests 912, core 1737, core212 1737, entityResolution 0, hadoop 1980, rag 217, services 0, sparkAnalytics 97, storage 64, all Passed; `checkScalaBoundary` clean; marker written by `markTestRun` (record 027) |
| Earlier check runs | B1 pass; S1 run 1 and 2, R1 failed only in hadoop deadline tests under load average 30-46 (records 008, 010); T1 failed on the genuine rag defect (record 016); R2 pass (record 023) |
| Code review | APPROVE (record 025), non-blocking follow-ups F-A, F-B, INFO envelope-bounds wording |

## 5. Consumer-ready artifacts (uncommitted; content SHA-256 stands in for a revision)

All are LOCAL PREPARATION P8-L1 seams, not accepted integration contracts.

| Artifact | SHA-256 | Consumer |
|---|---|---|
| `modules/storage/EMBEDDING-LOCAL.md` (storage public surface, layout, state machine, key/collision policy, fingerprint encoding, limits) | `de5c8bc6...12553d` | Phase 7 storage (to replace the seam); rag |
| `modules/rag/EMBEDDING-RAG-LOCAL.md` (rag surface, entry point, exit codes, versions) | `a43b5165...4473e6` | Phase 9 rag / services |
| `modules/rag/src/main/resources/embedding/provider-config.example.conf` | `4a6420df...ae672eac` | Human approval of D1 |
| `modules/rag/src/main/resources/embedding/fixtures/p8-l1-fixture-v1.json` | `9eb9f381...63d8b4e2` | Regression fixture |
| `prompts/embedding/semantic-context-v1.md` | `42d4a68e...0b9e76` | Phase 9 synthesis prompt (must include its consumer rules) |
| `prompts/embedding/{render-v1,chunk-v1,fake-embedder-v1,provider-config-v1,README}.md` | listed below | Phase 9, Phase 6 export design |
| Concatenated sorted P8-L1 Scala sources (storage, rag, adversarial) | `4111fee1...a886acde` | Integrity reference for the reviewed state |

Full SHA-256 values:

```text
de5c8bc65276ac20ac604b670ff2dd20bdc75b9bfdd51032f439b9c5cb12553d  modules/storage/EMBEDDING-LOCAL.md
a43b516555dbc79c6f168fee1debfc9859eb0621a40b1924d291299abb4473e6  modules/rag/EMBEDDING-RAG-LOCAL.md
4a6420dfd49ce795898a6fc752455801eb6f5bdd1358fc6153eac312ae672eac  modules/rag/src/main/resources/embedding/provider-config.example.conf
9eb9f3816e7e93781b8a42540f1f0786591f4edd2e93e89c6fc9ab5063d8b4e2  modules/rag/src/main/resources/embedding/fixtures/p8-l1-fixture-v1.json
d76efb432df59dbcd38db5b970631b545fcc87d765fff7a509088685a857cad0  prompts/embedding/README.md
3aa0bfd89001397d012b9319c107643f08e48bc152d862352423169944b66873  prompts/embedding/chunk-v1.md
ce608ed858e7c34f0f79be69e1ccf021058b579202f6a11e9093952e048b26e1  prompts/embedding/fake-embedder-v1.md
f6f72d08e1d208467e7a027ab1f9e166429266b7c99911eca4cdfb117eb0ee58  prompts/embedding/provider-config-v1.md
9d1eae649d8a6291dd6bc2a605d7b905ca3ba06c39934f75990da7d10fb0c59d  prompts/embedding/render-v1.md
42d4a68e45925f9030565f8710dc19381d79cd8ac0d51f2603fd7edae7bb9e76  prompts/embedding/semantic-context-v1.md
021ccd050c50dfbe99c78e14540823868606101fd6359dbd51111b0e3ffc3bec  git diff build.sbt
4111fee16991358efd50639b749793e07f7235469ce3e094828477daa886acde  sorted concatenation of P8-L1 *.scala (storage, rag, adversarial)
```

## 6. Dependencies and rerun

Record 019 (D1-D9). Local rerun commands:

```bash
cd /home/namkhanh/ScholarChain-phase08-embedding
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 storage/test rag/test
bash docs/agent-runs/phase-08/p8-l1/runs/abcd-final/run-abcd.sh "$PWD" target/p8l1-runs/<NEW_STATE_DIR> <NEW_OUT_DIR>
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check
```

## 7. Human decisions needed

1. Accept or reject this local slice (code-reviewer APPROVE; final check green).
2. `semantic-context-v1`: freeze at the current bytes or bump to v2 (record 025).
3. Whether to delete the 768 synthetic `/tmp/p8t1-*` directories left by T1 test runs (not
   deleted; synthetic data only).
4. Whether to commit this slice (commits only with explicit approval and an exact allowlist).
5. Optional follow-ups: F-A (test-engineer), F-B and envelope-bounds wording (storage/rag docs),
   D8 (`requiredTestProjects`), D3 requests to domain-engineer.

## 8. Next acceptance gate

Human acceptance of the P8-L1 local slice. Full Phase 8 stays OPEN until D1, D2 and D4 (approved
provider configuration with verified quota, separate spending/AWS authorization, published Phase 7
ports) are released and a bounded real ingestion is run and reviewed.
