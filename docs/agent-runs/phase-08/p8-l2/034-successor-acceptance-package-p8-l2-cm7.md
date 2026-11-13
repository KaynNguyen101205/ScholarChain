# Record 034: P8-L2 successor acceptance package after CM-7 and different-run recovery (PROPOSAL)

Author: orchestrator, 2026-11-13.

- This record is a proposal. It records no acceptance and authorizes no staging, commit, merge or push.
- It supersedes record 028 as the current package. Records 000-033a stay unchanged, including the frozen
  expectations (001, 016, 023, 031) and the CM-6c exception.
- Full Phase 8 remains OPEN. The D-1..D-6 consultation (record 030) was a read-only assessment and did not
  approve D-1..D-6.

## 1. Snapshot

| Item | Value |
|---|---|
| Worktree | `/home/namkhanh/ScholarChain-phase08-embedding` |
| Branch | `phase-08-embedding-local` |
| HEAD | `eed8da8ec816e5393cdbf1f3a089a803eecc8c29`, unchanged |
| Index | 0 staged paths |

**Implementation, test and documentation paths: 18.**
- Manifest: `034a-successor-code-snapshot.SHA256SUMS`, SHA-256
  `95c7e4c78e4d1a1d39c966b952d8fb90061850a3d1ba5a1a80fe7d593adb3bf7`.
- It lists the same 18 paths as `028a`. Two hashes changed:
  - `modules/storage/EMBEDDING-LOCAL.md` (documentation only);
  - `CarriedMetadataSpec.scala` (+6 tests).
- **No production Scala file changed in this round.**

| SHA-256 | Path | Owner |
|---|---|---|
| `558f02dd0c3d41fddfff93bf44e35d57dbbcc58fe6258062e2a7840afae46f6f` | `modules/storage/EMBEDDING-LOCAL.md` | storage-engineer |
| `93736766b39e3e8e7b1167dfae7619ec1fa60618fc4bdd78d913056cc35d2b22` | `modules/storage/src/main/scala/scholarchain/storage/embedding/EmbeddingIngestion.scala` | storage-engineer |
| `793e3b02ae4fa1cb8e7779720635faa092146043e5c55558291bc160ef2e316c` | `.../storage/embedding/EmbeddingProvider.scala` | storage-engineer |
| `54f9c8167a4389c5afbc62dab73ac281fb14c0855baecd81f3b73a2ea4c85122` | `.../storage/embedding/LocalGenerationStore.scala` | storage-engineer |
| `560daa9dab9bbaf8062dacb701949a16c5a32e88e459ca9db58049698290c12a` | `.../storage/embedding/LocalVectorQuery.scala` | storage-engineer |
| `fe1693a4b4cc945cd485585e11cbd9c6c287aa1e445233a10cc22a853deb8d55` | `.../storage/embedding/ManifestQueue.scala` | storage-engineer |
| `c507f35104b4a43ab97374013840dfcf52b7f5c9645811abd1b5e66a27fba39f` | `.../storage/embedding/MetadataRecords.scala` | storage-engineer |
| `bd0e24be0e80c552afb0cdccc84de9e5ed7c22ac6d36780598e9550267a66f16` | `modules/storage/src/test/.../CarriedIdentitySpec.scala` | storage-engineer |
| `9202fbf4fda603de90368613603004b2a68c830ff816a9ddc6074096beb44db7` | `modules/storage/src/test/.../CarriedMetadataReconciliationSpec.scala` | storage-engineer |
| `28e4a87fb34804e24448c70fec4c80bd37d16ad6415a1872013e52d4a782723a` | `modules/storage/src/test/.../P8l2PoliciesSpec.scala` | storage-engineer |
| `54606784660e8baa9d1ccded06805d70b21f82a927d1beacd2f1fdda17936eb2` | `modules/storage/src/test/.../ReviewRepairsSpec.scala` | storage-engineer |
| `175b4be8094adeaedf2f85c4d451b241c1a35cd88536fdfbe0a38e333b7d4405` | `tests/adversarial/embedding/.../CarriedMetadataSpec.scala` | test-engineer |
| `0a3ff951061b9df77a6fea8d4d1c7b938a954dafb052f46e607b76275c8e448b` | `tests/adversarial/embedding/.../P8l2Support.scala` | test-engineer |
| `11557d6a81a4cf7e771c357686de53123243930254bfc769e98d6dd7049e26b8` | `tests/adversarial/embedding/.../Pb1MetadataUpdateSpec.scala` | test-engineer |
| `a10ae9d6e79dec73baf04e9538a935334661e5dd9b533fa43f024ab250785b55` | `tests/adversarial/embedding/.../Pb2FailureIsolationSpec.scala` | test-engineer |
| `76609db74c5f089cdfcb93040a879df857d267a3686cb48b2438ba73dc9f17b9` | `tests/adversarial/embedding/.../Pb5CarriedIdentitySpec.scala` | test-engineer |
| `0a72297a0d0be772e0a5b940b44ca4501dc1ddb0497f87c95e1b046568ca443b` | `tests/adversarial/embedding/.../RetryBoundsSpec.scala` | test-engineer |
| `14b015b68ca1c9a55651024493b42e654414404011cac09fae8b85c6f5341d82` | `tests/adversarial/embedding/.../SwitchPrecheckSpec.scala` | test-engineer |

**Evidence.**
- Location: `docs/agent-runs/phase-08/p8-l2/**`, records 000-034 plus `gates/` and `runs/`.
- Manifest: `034b-successor-evidence.SHA256SUMS` covers every file there except 034 and 034b.

**Unchanged and verified:**
- `modules/core`, `core212`, `build.sbt`, `project/*`, `modules/rag/**`, `prompts/**`;
- the 21 semantic-context v1 files (`005a`: OK after the final check);
- other worktrees.

## 2. CM-7: reconciliation with different producer runs

- Frozen in record 031 before the test was written.
- Observed by test-engineer, `CarriedMetadataSpec`, 4 tests (record 032, corrected in 033).

| Item | Expected (record 031) | Observed |
|---|---|---|
| Fixture | A's producer Ra, B's producer Rb, Ra ≠ Rb; versions equal (`render-v1`); B updated to p1 while selected | as expected |
| Outcome of the switch back to A (R2 carried) | SELECTED, exit 0, **0 calls**, `metadataUpdated` 1, one `carried-metadata-reconciled` event | same |
| Served metadata | `sourcePointer` p1; source keys = B's; identity keys = A's; model keys = fpA's; metadata `runId` = reconciling run c7-4 | same; the exact composed map matches a test-side oracle |
| Served provenance | equals B's in every field, so `runId` = **Rb** | same |
| Files | vector key and A's vector bytes unchanged; B unchanged; exactly 1 new file (A's record) | same |

**Conclusion:** the documented reconciliation rule holds when producer runs differ. No finding was routed.

## 3. CM-8: interruption after the reconciled commit, then recovery by a DIFFERENT run

- Frozen in record 031.
- Observed by test-engineer, `CarriedMetadataSpec`, 2 tests.
- The interruption uses an in-process seam at `generation-validated`, after `store.commit` and before
  `select`. CR14 found it sound. It was not cross-checked against a child-JVM halt.

| Step and attribution | Expected | Observed |
|---|---|---|
| c8-4 interrupted: selection | unchanged (B) | `selected.json` bytes unchanged (B) |
| c8-4 interrupted: commit | A's `committedByRunId` = c8-4 | c8-4 |
| c8-4 interrupted: record writer | A's R2 references record R; metadata `runId` c8-4, p1, fpA keys, provenance Rb | same |
| c8-5 (different run): outcome | SELECTED A, 0 calls, `metadataUpdated` 0, no reconcile event | same; no file created |
| **Record writer** | served record = R, metadata `runId` **c8-4** | c8-4 |
| **Selection** | `selectedByRunId` **c8-5** | c8-5 |
| **Commit** | A's `committedByRunId` **c8-5** | c8-5 |

**Conclusion:** this satisfies the existing documented local contract (record 031; `EMBEDDING-LOCAL.md`
interrupted-switch branch 3). One served record carries three distinct attributions: writer, committer
and selector. No test requires the served record to claim the promoting run.

**Deferred to D-2/D-4, with no redesign:**
- which run a served record should claim;
- whether serving membership may span writer runs;
- the run vocabulary (`loadRunId`/`producerRunId`);
- pre-top-K run gating.

**Correction:** the consultation (record 030) said "`committedByRunId` = run 4" for a different-run
recovery. That was wrong, and was corrected before testing; the observed value is the recovering run.

## 4. Preserved and documented

- **CM-6c exception**, where only the provenance `runId` differs:
  - unchanged; A's own record is served (record 023 s2 rule 3);
  - its test is byte-identical;
  - the document states it is unchanged by CM-7 and CM-8.
- **Malformed-`metadataRecord` fallback: an unresolved, untested integrity limitation.** In
  `EMBEDDING-LOCAL.md` "Query check" and Limitations:
  - A present but non-string value is read as absent (`LocalFiles.optStr`,
    `LocalGenerationStore.scala:376`).
  - The query then silently serves the vector file's own, possibly older, metadata.
  - `select` and `verify` detect it only until the next ingestion commit of that generation. That
    commit re-records the manifest and reports an ordinary outcome. This is inferred from code and not
    tested (CR14 F1, P8-S15, CR15).
  - Query-time integrity is documented as partial:
    - implemented: missing vector, record hash and reference, identity agreement;
    - not applied at query time: the manifest, vector-file-to-entry agreement, write checks, the text
      pointer.
  - **Complete query-time integrity is not claimed.**

## 5. Gates and review (this round)

| Gate | Result | Record |
|---|---|---|
| Focused `rag/testOnly ...CarriedMetadataSpec` | 25/25 | 032 |
| Independent `rag/testOnly scholarchain.adversarial.embedding.*` | 226/226 | 032 |
| P8-CR14 | REQUEST_CHANGES on documentation only (F1); tests approvable; F2 count corrected | 033 |
| P8-CR15 (documentation delta) | **APPROVE** | 033a |
| **Single final `sbt check`, JDK 17**, run after the test and code snapshot settled (21:58:33Z-22:05:56Z) | **exit 0, 0 `*** FAILED ***`**; contractTests 912, core 1737, core212 1737, entityResolution 0, hadoop 1980, **rag 299**, services 0, sparkAnalytics 97, **storage 122**, all Passed; `checkScalaBoundary` clean; marker 16:05:56 CST; log `d80d0b63...9555` (`gates/O-check-cm7/check.log.gz`, `356b9132...05e6`) | this record |
| Coverage | The check started with `CarriedMetadataSpec` at `175b4be8...` (recorded in `before-check.txt`). The only input changed after its start is `EMBEDDING-LOCAL.md` (P8-S15, 15:59:40 CST, documentation only, read by no test). | this record |

**Not re-run:** Runs A-D and the module `storage/test`. No production code changed since record 028, so
their evidence (records 025, 027) still covers the executable inputs, and the full check re-ran
`storage` 122 and all suites. No competing full build was run.

## 6. HQ summary

- **No graph/index serving release is implemented.**
  - Phase 8 has only a local per-index `selected.json`.
  - Phase 7 has only a per-run `_PUBLISHED.json` and a `publishedQuery` filter applied after top K.
  - Nothing pairs a graph load with vector index versions.
- **Phase 8 serving membership can span writer runs.**
  - Carried chunks keep their writer's run.
  - Reconciled records claim the reconciling run.
  - After an interrupted promotion, a record's writer can differ from its committer and selector (CM-8).
- **Therefore a pre-top-K filter on one serving `loadRunId` requires an approved membership and
  publication design** (D-2/D-4). As shown in record 030, a single-run `$eq` filter would drop carried
  chunks.
- **Request behaviour during promotion needs an owner decision.**
  - Today a request that started on V0 is refused (`fingerprint-mismatch`) after promotion. It fails
    closed and does not mix V0 and V1.
  - Historical concurrent serving is not automatically required.
- **D-6 adapter consolidation remains a proposal** pending approved contracts (Phase 7B R028 D-6;
  record 018).
- **Real-service behaviour remains unverified.** That covers S3 Vectors, Neptune, DynamoDB and the
  providers. All evidence comes from fakes.

## 7. Open items for the owner

1. Accept, edit or reject the local rule, including the CM-6c exception and the CM-8 attribution split.
2. Optional wording (CR15 I1/I3), and a test pinning the malformed-fallback behaviour or its loss of
   detection: separate orders if wanted.
3. Deferred, LOW: the scaladoc at `MetadataRecords.scala:175-176` (record 026). Changing it now would
   invalidate the final check's coverage.
4. Still open:
   - D-1..D-6 PENDING;
   - PB3-real and PB5-real;
   - D1-D9;
   - Bedrock quota UNVERIFIED;
   - `/tmp/p8t1-*` cleanup;
   - the RAG and infra confirmations listed in record 030.
5. Commit authorization, if wanted: the 18 paths of `034a` plus `docs/agent-runs/phase-08/p8-l2/**`.
