# Record 044: P8-L1 successor acceptance and commit package (PROPOSAL)

Author: orchestrator, 2026-11-13. Proposes acceptance of **LOCAL PREPARATION ONLY**. It does not
record human acceptance and does not authorize staging, committing, pushing or merging. Nothing is
staged (`git diff --cached --name-only` = 0). Full Phase 8 remains OPEN.

## 0. Supersession

Records **032** (acceptance package), **034** (inventory) and **035** (staging commands) are
**SUPERSEDED** by this record, **045** (`045-commit-inventory-successor.tsv`) and **046**
(`046-staging-commands-successor.txt`). They are kept unchanged as historical evidence and are part of
the proposed commit only as history; record 035 must not be executed. Reason: the PB3/PB4 repairs
(records 036-043) changed implementation, tests and documents after record 032's snapshot.

## 1. Final snapshot and the evidence that covers it

Worktree `/home/namkhanh/ScholarChain-phase08-embedding`, branch `phase-08-embedding-local`, HEAD
`234cc8ccafaa29a6a35791bcc91c0465b687d8df` (baseline, unchanged), uncommitted changes per record 045.
Final `git status`: ` M build.sbt` plus untracked additions only; `git diff --stat`: `build.sbt | 12
+++++++++++-` (11 insertions, 1 deletion); no deleted path; nothing staged.

| Byte identity (re-computed by the orchestrator after the last change) | SHA-256 |
|---|---|
| Sorted concatenation of all 61 P8-L1 `*.scala` files (storage, rag, adversarial) | `6fc5571bbb9b6f7573852e0d827c01f64451a5adad7a7d7c312779989b169772` |
| Sorted concatenation of the 10 test resource (golden) files | `ea630579de76f54afab1b70d6658e36c06779b1c8a11881097f261a8634bd4ec` |
| `git diff build.sbt` | `021ccd050c50dfbe99c78e14540823868606101fd6359dbd51111b0e3ffc3bec` |
| `provider-config.example.conf` / `p8-l1-fixture-v1.json` | `4a6420df...ae672eac` / `9eb9f381...63d8b4e2` (unchanged since record 028) |
| Every proposed file | record 045 |

| Evidence | What it covers | Covers final bytes? |
|---|---|---|
| Integrated `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`, record 040 (exit 0; contractTests 912, core 1737, core212 1737, entityResolution 0, hadoop 1980, rag 237, services 0, sparkAnalytics 97, storage 75, all Passed; marker by `markTestRun` 10:28:07.767) | All Scala, test resources and build | **Yes**: no non-`.md` file under build.sbt, project, modules, prompts, tests is newer than the marker |
| Runs A-D replay on clean state, record 040 (`runs/abcd-pb3pb4/`) | Entry point and storage on the repaired code | **Yes** (same Scala bytes) |
| Focused gates: PB3 reproduction failed before the repair (3/5), passed after (5/5); storage/test 75/75; adversarial 164/164; rag/test 237/237 (records 037-039) | Repairs | Yes |
| code-reviewer P8-CR5 APPROVE (record 042) | PB3/PB4 code, tests, goldens, acceptance scope | Yes (code unchanged since; reconfirmed in P8-CR6 and P8-CR7) |
| code-reviewer P8-CR6 (REQUEST_CHANGES, doc) then P8-CR7 **APPROVE** (record 043) | `EMBEDDING-LOCAL.md` and `semantic-context-v1.md` final text | Yes |

Documents changed after the check: `modules/storage/EMBEDDING-LOCAL.md` (P8-S7, final
`74f3b227...a6d28`). No test or code reads it (grep: comments only), so the check result stands; its
text is covered by P8-CR7.

Machine contention: at the integrated check, sbt JVMs from other sessions were running in
`~/ScholarChain-phase06` and `~/ScholarChain` (record 040, `gates/O40/before-check.txt`); hadoop
passed; no deadline was changed.

## 2. Runs A-D, expected (record 002) versus observed (record 040, repaired code)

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

Generations 5, 5, 9, 10; keys and revisions identical to records 011 and 026; after C, config A
query refused (exit 3) and config C returns unit 1 top-1 (exit 0). Committed generations carry
manifests; the failed fake-hash-c generation has none and is not selectable.

## 3. PB3 and PB4 outcomes

- **PB3 resolved locally.** Original failure independently reproduced (record 037: after a crash
  between commit and select, a later run selected a generation serving leftover R3, never served and
  not in the input). Repair (record 038): intended manifest recorded at commit; `select` refuses a
  generation whose persisted live set, fingerprint, membership digest or intended manifest disagree,
  or whose live vectors fail validation; a non-selected target's candidate is exactly the run's
  eligible input plus selected-generation chunks absent from the input; leftovers excluded with
  events, files kept. Coverage: interrupted-rebuild recovery, resume, subsequent successful rebuild,
  crash between the two commit writes, prior selection preserved, unrelated indexes unchanged
  (GenerationCompletenessSpec 11, Pb3CommitSelectCrashSpec 5). Promotion item retained: the real
  S3 Vectors adapter needs an equivalent manifest-checked selection.
- **PB4 resolved.** `semantic-context-v1` stays **v1** (no accepted v1 existed, record 029; no rendered
  byte changed in P8-R4). Ten hand-written goldens (5 rag, 5 independent) pin exact UTF-8 bytes;
  overflow-rejection tests kept. Final v1 binding set (validated after `rag/test` 237/237 and the
  integrated check):

| Element | SHA-256 / value |
|---|---|
| `prompts/embedding/semantic-context-v1.md` | `219082533a38ead8ed1b99a9ef302509b615348d253364f0384f0d91ec5acbbc` |
| `SemanticContextV1.scala` | `0be5ef97f3799ccd395b2bc38c02981a072b4cc1ad991cabbd33f809e81ea18e` |
| rag `package.scala` | `2dcd57d7cf53b39877f9fe387d3cf00672fa4704f6e3dc512879a93a43b87e51` |
| `FakeEmbedder.scala` | `269ddf6e09040060550649e1df9125ba7fb66e722288b5d3251bc6c2d14f2698` |
| storage `LocalDocumentStore.scala` | `8c42a2d73de527e93040fb413c2e4cdf9910de3bb1a0105e906ea755bb7a64d3` |
| storage `EmbeddingModel.scala` | `739b418989e2c9a0b14543ca5d5c36174edffd40870cae62a59c1ce112e4aa7a` |
| JSON writer | upickle/ujson `4.4.1` (`project/versions.properties:22`) |
| rag goldens g0-g4 | `16939f46...5e3e`, `707a5e3b...71ce`, `7946c948...fd78`, `2c333ad2...4ce7`, `50c6bfd3...b258` |
| independent goldens g0-g4 | `89fee42e...fd53`, `072a58b4...0536`, `9d56ae0b...1561`, `6d7cdbb3...e1a0`, `b72a361f...6888` |

Full golden hashes are in record 045.

## 4. Promotion blockers retained (documented in `modules/storage/EMBEDDING-LOCAL.md`)

| # | Blocker | Status |
|---|---|---|
| PB1 | Metadata-only changes treated as already current (stale filterable metadata and provenance) | Open; needs a metadata update/invalidation policy (storage-engineer with domain-engineer); pinned by `ReviewRepairsSpec` "F2 pinned limitation" |
| PB2 | One permanent provider failure rejects every unit in its batch | Open; needs an accepted failure-isolation policy; pinned by "F3 pinned decision" |
| PB5 | A model switch compares carried chunks by content revision only, not vector key, so it can restore another generation's key-bearing fields (e.g. documentType) | Open, found in P8-CR5; not fixed (outside PB3/PB4 scope; a one-condition code fix is available for a human decision); not test-pinned |
| PB3-real | Real S3 Vectors adapter needs an equivalent of the manifest-checked selection | Open promotion item |
| PB3, PB4 | — | Resolved locally (section 3) |

## 5. Proposed commit scope and exclusions

Inventory: record 045 (category, path, status, owner, purpose, bytes, sha256), reconciled with
`git status --porcelain=v1 --untracked-files=all`: 329 entries (1 modified, 328 added, 0 deleted), all
classified, 0 unmatched; plus records 044, 045, 046 = **332 paths**. Staging commands: record 046
(literal quoted paths, 7 groups). Inventory hashes verified with `sha256sum -c`.

| Category | Paths | Owner |
|---|---|---|
| implementation | 21 (`build.sbt` M; 11 storage; 9 rag) | build-engineer, storage-engineer, rag-engineer |
| tests | 51 (storage 13; rag 9 Scala + 5 goldens; independent 19 Scala + 5 goldens) | storage-engineer, rag-engineer, test-engineer |
| configuration example | 1 | rag-engineer |
| fixture | 1 | rag-engineer |
| documentation | 2 | storage-engineer, rag-engineer |
| policy documentation | 6 | rag-engineer |
| phase evidence | 247 + 3 package files | orchestrator-assembled, human-owned |

Size 15,147,014 bytes in inventoried files. The two large logs are **retained uncompressed** as
ordered (`gates/baseline-check/check.out.txt` 5,250,482 B; `gates/B1/check.out.txt` 5,247,599 B).

Exclusions (ignored or outside the worktree; verified): `.claude/.last-test-run`; all build output
and runtime state (`target/`, incl. `target/p8l1-gates/**` and `target/p8l1-runs/**`;
`modules/*/target/`, incl. `modules/rag/target/p8-embedding-test-tmp/`; `project/target/`,
`project/project/`, `tests/contracts/target/`, `.variants/`); `/tmp/p8t1-*` (768 directories, record 031,
unchanged) and the session scratchpad; credentials (none; only deliberate fake secret-shaped test
values); unrelated work (none outside `build.sbt` rag block, `modules/storage/**`, `modules/rag/**`,
`prompts/embedding/**`, `tests/adversarial/embedding/**`, `docs/agent-runs/phase-08/**`).

Notes: `runs/*/run-abcd.sh` and `gates/O40/replay-and-check.sh` are evidence copies of orchestrator
scripts, not approved `scripts/**`. A host with secret scanning may flag the fake `AKIA...` test value.

## 6. Proposed acceptance statement (for the human to adopt, edit or reject)

> P8-L1 is accepted as **local preparation only** at the snapshot identified in record 044 section 1
> (Scala concatenation `6fc5571b...9772`, test resources `ea630579...d4ec`, `build.sbt` diff
> `021ccd05...3bec`, inventory record 045). It is neither an acceptance of Phase 8 nor of any
> integration contract.
>
> **Independently checked by the orchestrator** (commands run, outputs inspected): integrated
> `sbt check` exit 0 with every project Passed and the marker written (record 040); Runs A-D on the
> repaired code matching every frozen count and invariant (record 040); the PB3 failure before the
> repair (2 failing assertions) and its pass after; storage/test, rag/test and adversarial totals from
> gate logs; byte identity of the checked snapshot and the absence of later non-document changes
> (section 1); no earlier accepted semantic-context v1 (record 029); `/tmp/p8t1-*` inventory (record 031).
>
> **Reported by agents, not re-derived by the orchestrator**: code-reviewer verdicts (final APPROVE,
> records 042-043), design rationale and per-suite counts in owner reports, the hand-derivation of
> golden bytes, ujson number/escaping rules (read from bytecode, confirmed by tests), the 5,000-unit
> load-test numbers, and the attribution of earlier hadoop failures to machine load.
>
> **NOT RUN**: any real provider call (Bedrock or Voyage), any AWS operation (S3, S3 Vectors,
> DynamoDB, SQS, RunLedger), real-data ingestion, Phase 6/7 integration, the course's bounded AWS
> ingestion, and any spending. Bedrock quota remains UNVERIFIED.
>
> Accepted with promotion blockers PB1, PB2, PB5 and PB3-real (section 4) and dependencies D1-D9
> (record 019) open.

## 7. Proposed commit message (not executed)

```text
phase-08: add P8-L1 local embedding preparation (queue, dedup, model rebuild)

Local preparation only; not an accepted integration contract. Full Phase 8 remains open.

- storage: scholarchain.storage.embedding local seam: durable manifest queue with retries and
  resume, local:// document store with hash verification, fake vector sink with validation,
  per-fingerprint generations with a generation-completeness invariant (intended manifest recorded
  at commit; manifest-checked selection; leftover chunks never merged), query fingerprint refusal,
  LOCAL-ONLY RunLedger-compatible event log, ingestion report.
- rag: scholarchain.rag.embedding render-v1, chunk-v1, deterministic fake-sha256-v1 embedder with
  fault injection, frozen fixture p8-l1-fixture-v1, configurations A/C/D, local entry point,
  semantic-context-v1 (frozen, golden-byte pinned), credential-free provider example (fake default;
  bedrock/voyage non-executable placeholders; execution disabled; quota UNVERIFIED).
- tests: storage 75 and rag module-local tests; independent adversarial tests under
  tests/adversarial/embedding (incl. PB3 crash reproduction and semantic-context goldens).
- evidence: docs/agent-runs/phase-08/p8-l1 records 000-046, gate outputs, Runs A-D.

Integrated sbt check exit 0 (rag 237, storage 75, all projects passed); Runs A-D match the frozen
expectations; code-reviewer APPROVE. NOT RUN: real providers, AWS, real data, spending.
Promotion blockers PB1, PB2, PB5, PB3-real and dependencies D1-D9 remain open.

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
```

## 8. Proposed staging and verification (not executed)

From the worktree root, only after explicit human approval of this exact path list:

```bash
git rev-parse --abbrev-ref HEAD            # expect phase-08-embedding-local
git rev-parse HEAD                         # expect 234cc8ccafaa29a6a35791bcc91c0465b687d8df
git diff --cached --name-only | wc -l      # expect 0
tail -n +2 docs/agent-runs/phase-08/p8-l1/045-commit-inventory-successor.tsv | awk -F'\t' '{print $7"  "$2}' | sha256sum -c --quiet
# then the git add commands in docs/agent-runs/phase-08/p8-l1/046-staging-commands-successor.txt
git diff --cached --name-only | wc -l      # expect 332
git diff --cached --name-only -- .claude target '*/target' | wc -l   # expect 0
```

Do not push or merge.

## 9. Remaining technical acceptance blockers

**None within local-preparation scope** (P8-CR7: no remaining technical acceptance blocker; all
in-scope gates passed on the final bytes).

Human decisions: (1) adopt, edit or reject section 6; (2) approve or decline the 332-path commit
(record 046); (3) PB5: fix now (one-condition code change, then focused tests, one check, review) or
keep as a promotion blocker; (4) approve or decline the bounded `/tmp/p8t1-*` cleanup (record 031).

Non-blocking follow-ups: CR3 F-A (hygiene test false-fail if `JAVA_TOOL_OPTIONS` is set); CR6
finding 3 (`SemanticContextV1GoldenSpec.scala:26-27` provenance comment); CR7 two INFO wording notes
in `EMBEDDING-LOCAL.md`; `document-not-utf8` detail includes JDK message text (observed on JDK 21,
not pinned); D8 (`requiredTestProjects`).
