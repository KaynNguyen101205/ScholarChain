# Record 053: P8-L1 final acceptance and commit package (PROPOSAL)

Author: orchestrator, 2026-11-13. Proposes acceptance of **LOCAL PREPARATION ONLY**. It does not
record human acceptance and does not authorize staging, committing, pushing or merging. Nothing is
staged (`git diff --cached --name-only` = 0). Full Phase 8 remains OPEN.

## 0. Supersession

Records **044**, **045**, **046** (successor package after PB3/PB4) and the earlier **032**, **034**,
**035** are **SUPERSEDED** by this record, **054** (`054-commit-inventory-final.tsv`) and **055**
(`055-staging-commands-final.txt`). They stay unchanged as history and appear in the inventory only as
superseded evidence; records 035 and 046 must not be executed. Reason: the PB5 repair and the
golden-provenance comment (records 047-052) changed implementation and test bytes after record 044.

## 1. Final snapshot and the evidence that covers it

Worktree `/home/namkhanh/ScholarChain-phase08-embedding`, branch `phase-08-embedding-local`, HEAD
`234cc8ccafaa29a6a35791bcc91c0465b687d8df` (unchanged). `git status`: ` M build.sbt` plus untracked
additions; `git diff --stat`: `build.sbt | 12 +++++++++++-` (11 insertions, 1 deletion); no deletion;
nothing staged.

| Byte identity (re-computed after the last change) | SHA-256 |
|---|---|
| Sorted concatenation of all 63 P8-L1 `*.scala` files (storage, rag, adversarial) | `57cdec777b5138d014a1bb6690145e3f7f4a312635bf49ef2753edad61c4715f` |
| Sorted concatenation of the 10 golden test resources | `ea630579de76f54afab1b70d6658e36c06779b1c8a11881097f261a8634bd4ec` (unchanged since record 044) |
| `git diff build.sbt` | `021ccd050c50dfbe99c78e14540823868606101fd6359dbd51111b0e3ffc3bec` |
| `provider-config.example.conf` / `p8-l1-fixture-v1.json` | `4a6420df...ae672eac` / `9eb9f381...63d8b4e2` |
| `EmbeddingIngestion.scala` (PB5) / `LocalGenerationStore.scala` (PB3) | `70929652...6837f1` / `2a1ab54c...413523` |
| `EMBEDDING-LOCAL.md` | `f0e442261cff7f5339b89c3fa4ce9db4b1ac3ff8e780252dadceb8a749fe64d6` |
| Every proposed file | record 054 |

| Evidence | Covers | Final bytes? |
|---|---|---|
| Integrated `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`, record 051: exit 0; contractTests 912, core 1737, core212 1737, entityResolution 0, hadoop 1980, rag 241, services 0, sparkAnalytics 97, storage 82, all Passed; `checkScalaBoundary` clean; marker by `markTestRun` 11:25:21.382 | All Scala, test resources, build | **Yes**: afterwards no non-`.md` file under build.sbt, project, modules, prompts, tests is newer than the marker; only evidence documents were added since |
| Runs A-D replay on clean state, record 051 (`runs/abcd-pb5/`) | Entry point and storage | **Yes** |
| Focused gates: PB5 reproduction failed before (1 failure), passes after; storage/test 82/82; adversarial 168/168; rag/test 241/241 (records 048-050) | Repairs | Yes |
| code-reviewer **P8-CR8 APPROVE** (record 052): PB5, preserved PB3/PB4 guarantees, comment fix, limitations, scope; final `EMBEDDING-LOCAL.md` read after P8-S8 | Code, tests, documents | **Yes**: no file changed after the review except evidence records |
| Earlier verdicts (P8-CR5 record 042, P8-CR6/CR7 record 043) | PB3/PB4 code and documents | Superseded in scope by P8-CR8 for changed files; still valid for unchanged files |

The full check was not re-run after record 051 because only evidence documents were added since
(per the order).

## 2. Runs A-D, expected (record 002) versus observed (record 051, final code)

| Count | A exp/obs | B exp/obs | C exp/obs | D exp/obs |
|---|---|---|---|---|
| input / unique / duplicate | 6/5/1 = 6/5/1 | 6/5/1 = 6/5/1 | 6/5/1 = 6/5/1 | 6/5/1 = 6/5/1 |
| already current | 0/0 | 5/5 | 1/1 | 4/4 |
| embedding calls | 5/5 | 0/0 | 4/4 | 1/1 |
| vectors written | 5/5 | 0/0 | 4/4 | 0/0 |
| rejected | 0/0 | 0/0 | 0/0 | 1/1 (dimension-mismatch, permanent, 1 attempt) |
| generations created | 5/5 | 0/0 | 4/4 | 1/1 |
| selected generation changed | 5/5 | 0/0 | 4/4 | 0/0 |
| exit | 0/0 | 0/0 | 0/0 | non-zero/2 |

Generations 5, 5, 9, 10; keys and revisions identical to records 011, 026, 040; state files
byte-identical to record 040's replay (event logs excluded); after C the config-A query is refused
(exit 3) and config C returns unit 1 top-1 (exit 0).

## 3. Repairs in this slice

- **PB3 resolved locally** (records 036-040): crash between commit and select can no longer serve
  leftover chunks; manifest-checked selection.
- **PB4 resolved** (records 036-043): `semantic-context-v1` stays v1, pinned by 10 hand-written goldens;
  binding set and hashes in record 044 section 3 (unchanged: `SemanticContextV1.scala`
  `0be5ef97...ea18e`, document `21908253...acbbc`). Golden provenance comment corrected in P8-R6
  (record 050); goldens unchanged.
- **PB5 resolved locally** (records 047-052).
  - Reproduced independently (record 048): A selected {R1, R2 documentType `researcher-profile`};
    B selected with R2 same text, documentType `researcher-profile-pb5-alt`, key
    `chk1:ee5723dd...`; switching back to A with R2 carried SELECTED A serving R2 under the obsolete
    key `chk1:f9f5e501...` and documentType `researcher-profile`.
  - Key evidence: the vector key is core `chk1` over (logical document ID, index, documentType,
    ordinal, content revision), so the two records have different keys with the same revision.
  - Repair (record 049): a chunk carried into a switch must be held by the target under the selected
    generation's vector key; otherwise the switch is blocked (`incomplete-relative-to-selected`, exit
    2, previous selection and committed live sets unchanged, nothing deleted). Reuse and already-current
    were already key-based; PB3 manifest validation unchanged.
  - After the repair the independent test passes via the blocked branch; the PB1 control (same key,
    non-key metadata difference) is unchanged and distinct.

## 4. Remaining promotion blockers and considerations (local limitations, documented)

| # | Item | Status |
|---|---|---|
| PB1 | Same-identity metadata-only changes (sourcePointer, provenance, ID lists, time window) are treated as already current or carried with stale metadata | Open; needs a metadata update/invalidation policy (storage-engineer with domain-engineer); pinned by `ReviewRepairsSpec` "F2 pinned limitation" and the PB1 controls |
| PB2 | One permanent provider failure rejects every unit in its batch | Open; needs an accepted failure-isolation policy; pinned by "F3 pinned decision" |
| PB3-real, PB5-real | The real S3 Vectors adapter needs equivalent manifest-checked selection and key comparison for carried chunks | Promotion items |
| Coverage-before-embedding | A switch that will be blocked can still send new units to the provider first (P8-CR8 INFO 5) | Promotion consideration (cost with a real provider) |

## 5. Proposed commit scope and exclusions

Inventory: record 054, reconciled with `git status --porcelain=v1 --untracked-files=all`: 389 entries
(1 modified, 388 added, 0 deleted), all classified, 0 unmatched; plus records 053, 054, 055 =
**392 paths**; staging commands record 055 (literal quoted paths, 7 groups); inventory hashes verified
with `sha256sum -c`.

| Category | Paths | Owner |
|---|---|---|
| implementation | 21 (`build.sbt` M; 11 storage; 9 rag) | build-engineer, storage-engineer, rag-engineer |
| tests | 53 (storage 14 Scala; rag 9 Scala + 5 goldens; independent 20 Scala + 5 goldens) | storage-engineer, rag-engineer, test-engineer |
| configuration example | 1 | rag-engineer |
| fixture | 1 | rag-engineer |
| documentation | 2 | storage-engineer, rag-engineer |
| policy documentation | 6 | rag-engineer |
| phase evidence | 305 + 3 package files (6 of them labelled SUPERSEDED) | orchestrator-assembled, human-owned |

Size 15,976,728 bytes in inventoried files. The two large logs remain uncompressed
(`gates/baseline-check/check.out.txt` 5,250,482 B; `gates/B1/check.out.txt` 5,247,599 B).

Exclusions (ignored or outside the worktree; verified): `.claude/.last-test-run`; all build output and
runtime state (`target/` incl. `target/p8l1-gates/**` and `target/p8l1-runs/**`; `modules/*/target/`;
`project/target/`, `project/project/`, `tests/contracts/target/`, `.variants/`); `/tmp/p8t1-*` (768
directories, record 031, unchanged) and the session scratchpad; credentials (none; only deliberate
fake secret-shaped test values); unrelated work (none outside the `build.sbt` rag block,
`modules/storage/**`, `modules/rag/**`, `prompts/embedding/**`, `tests/adversarial/embedding/**`,
`docs/agent-runs/phase-08/**`).

Notes: `runs/*/run-abcd.sh` and `gates/O40|O51/replay-and-check*.sh` are evidence copies of
orchestrator scripts, not approved `scripts/**`. A host with secret scanning may flag the fake
`AKIA...` test value.

## 6. Proposed acceptance statement (for the human to adopt, edit or reject)

> P8-L1 is accepted as **local preparation only** at the snapshot identified in record 053 section 1
> (Scala concatenation `57cdec77...715f`, test resources `ea630579...d4ec`, `build.sbt` diff
> `021ccd05...3bec`, inventory record 054). It is neither an acceptance of Phase 8 nor of any
> integration contract.
>
> **Independently checked by the orchestrator**: integrated `sbt check` exit 0 with every project
> Passed and the marker written (record 051); Runs A-D on the final code matching every frozen count
> and invariant (record 051); the PB3 and PB5 failures before their repairs and their passes after;
> storage/test 82/82, adversarial 168/168 and rag/test 241/241 from gate logs; byte identity of the
> checked snapshot (section 1); no earlier accepted semantic-context v1 (record 029); `/tmp/p8t1-*`
> inventory (record 031).
>
> **Reported by agents, not re-derived by the orchestrator**: code-reviewer verdicts (final APPROVE,
> record 052), design rationale and per-suite counts, hand-derivation of golden bytes, ujson
> number/escaping rules, the 5,000-unit load-test numbers, and the attribution of earlier hadoop
> failures to machine load.
>
> **NOT RUN**: any real provider call (Bedrock or Voyage), any AWS operation (S3, S3 Vectors,
> DynamoDB, SQS, RunLedger), real-data ingestion, Phase 6/7 integration, the course's bounded AWS
> ingestion, and any spending. Bedrock quota remains UNVERIFIED.
>
> Accepted with PB1, PB2 and the real-adapter promotion items (section 4) and dependencies D1-D9
> (record 019) open.

## 7. Proposed commit message (not executed)

```text
phase-08: add P8-L1 local embedding preparation (queue, dedup, model rebuild)

Local preparation only; not an accepted integration contract. Full Phase 8 remains open.

- storage: scholarchain.storage.embedding local seam: durable manifest queue with retries and
  resume, local:// document store with hash verification, fake vector sink with validation,
  per-fingerprint generations with a generation-completeness invariant (intended manifest recorded
  at commit; manifest-checked selection; leftover chunks never merged) and identity-checked carried
  chunks on a switch, query fingerprint refusal, LOCAL-ONLY RunLedger-compatible event log.
- rag: scholarchain.rag.embedding render-v1, chunk-v1, deterministic fake-sha256-v1 embedder with
  fault injection, frozen fixture p8-l1-fixture-v1, configurations A/C/D, local entry point,
  semantic-context-v1 (frozen, golden-byte pinned), credential-free provider example (fake default;
  bedrock/voyage non-executable placeholders; execution disabled; quota UNVERIFIED).
- tests: storage 82 and rag module-local tests; independent adversarial tests under
  tests/adversarial/embedding (incl. PB3 crash and PB5 identity reproductions, goldens).
- evidence: docs/agent-runs/phase-08/p8-l1 records 000-055, gate outputs, Runs A-D.

Integrated sbt check exit 0 (rag 241, storage 82, all projects passed); Runs A-D match the frozen
expectations; code-reviewer APPROVE. NOT RUN: real providers, AWS, real data, spending.
PB1, PB2, real-adapter promotion items and dependencies D1-D9 remain open.

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
```

## 8. Proposed staging and verification (not executed)

```bash
git rev-parse --abbrev-ref HEAD            # expect phase-08-embedding-local
git rev-parse HEAD                         # expect 234cc8ccafaa29a6a35791bcc91c0465b687d8df
git diff --cached --name-only | wc -l      # expect 0
tail -n +2 docs/agent-runs/phase-08/p8-l1/054-commit-inventory-final.tsv | awk -F'\t' '{print $7"  "$2}' | sha256sum -c --quiet
# then the git add commands in docs/agent-runs/phase-08/p8-l1/055-staging-commands-final.txt
git diff --cached --name-only | wc -l      # expect 392
git diff --cached --name-only -- .claude target '*/target' | wc -l   # expect 0
```

Only after explicit human approval of this exact path list; do not push or merge.

## 9. Remaining local acceptance blockers

**None.** All in-scope gates passed on the final bytes and the final review approves (P8-CR8: no
correctness, data-loss, ownership or overclaim defect).

Human decisions: (1) adopt, edit or reject section 6; (2) approve or decline the 392-path commit
(record 055); (3) approve or decline the bounded `/tmp/p8t1-*` cleanup (record 031).

Non-blocking follow-ups, classified:
- In local scope, documentation: `EMBEDDING-LOCAL.md:502-503` example ("a leftover") should read "a
  retired entry or a vector from an uncommitted run" (P8-CR8 INFO 1).
- Out of local scope: `Pb5CarriedIdentitySpec.scala:29-31` historical "expected to FAIL" header;
  `EMBEDDING-LOCAL.md:268-270` already-current definition omits the key; ragged wraps; CR3 F-A hygiene
  test and `JAVA_TOOL_OPTIONS`; `document-not-utf8` JDK message text; D8 `requiredTestProjects`.
- Promotion: coverage-before-embedding; PB1; PB2; real-adapter equivalents.
