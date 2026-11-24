# Record 005: Phase 8 -> Phase 9 handoff, `semantic-context-v1` (local)

Author: orchestrator, 2026-11-13. Format: the accepted P8-L1 handoff format (record 028 section 5,
record 044 section 3 binding set). Category: LOCAL PREPARATION. This publishes the frozen v1 format
to the Phase 9 owner (`rag-engineer`, worktree `/home/namkhanh/ScholarChain-phase09-rag`) for
independent verification. It is not an accepted integration contract and not Phase 8 completion.
Nothing was written to the Phase 9 worktree; the verification command below was dry-run from it
read-only.

## 1. Source revision

| Item | Value |
|---|---|
| Source commit | `33ca7b01736c2ced48a98b265d21efca7d48d4d9` ("feat(embedding): add verified local embedding preparation"), branch `phase-08-embedding-local` |
| Acceptance | P8-L1 LOCAL PREPARATION ONLY, records 053 (statement) and 056 (human acceptance, verbatim); PB4 resolution: v1 stays v1, pinned by 10 hand-written goldens (records 036-044) |
| Equal at | `eed8da8` (HEAD at the start of P8-L2; docs-only child) and the P8-L2 working tree before any P8-L2 implementation change: all 21 files byte-identical (checked) |
| Reachable from the Phase 9 worktree | yes: `git -C /home/namkhanh/ScholarChain-phase09-rag cat-file -t 33ca7b0` = `commit` (shared object store; the Phase 9 branch itself is at `234cc8c` and does not contain these files) |
| JSON writer | upickle/ujson `4.4.1` (`project/versions.properties`, key `upickle`), defaults: no indentation, `escapeUnicode` false, `sortKeys` false |
| P8-L2 constraint | The P8-L2 orders forbid changes to every file below; the final P8-L2 package re-verifies them |

## 2. Exact paths and expected SHA-256

Manifest file: `docs/agent-runs/phase-08/p8-l2/005a-semantic-context-v1.SHA256SUMS` (21 lines,
`<sha256>  <path>`), SHA-256 of the manifest itself:
`17889d4a0c7483a4833559c9a72888318149c7a9b035286fd5f6d71e6d9fd878`.

| Role | Path | SHA-256 | Bytes |
|---|---|---|---|
| Format specification (consumer rules section is mandatory in any consuming prompt) | `prompts/embedding/semantic-context-v1.md` | `219082533a38ead8ed1b99a9ef302509b615348d253364f0384f0d91ec5acbbc` | 21,493 |
| Builder | `modules/rag/src/main/scala/scholarchain/rag/embedding/SemanticContextV1.scala` | `0be5ef97f3799ccd395b2bc38c02981a072b4cc1ad991cabbd33f809e81ea18e` | 13,689 |
| Builder dependencies | rag `package.scala`; `FakeEmbedder.scala`; storage `LocalDocumentStore.scala`; storage `EmbeddingModel.scala`; `project/versions.properties` | see manifest | |
| rag goldens g0-g4 | `modules/rag/src/test/resources/embedding/golden/semantic-context-v1/*.json` | `16939f46...5e3e`, `707a5e3b...71ce`, `7946c948...fd78`, `2c333ad2...4ce7`, `50c6bfd3...b258` | 803, 3,531, 4,886, 2,015, 835 |
| independent goldens g0-g4 | `tests/adversarial/embedding/src/test/resources/p8t3-golden/semantic-context-v1/*.json` | `89fee42e...fd53`, `072a58b4...0536`, `9d56ae0b...1561`, `6d7cdbb3...e1a0`, `b72a361f...6888` | 797, 2,915, 1,689, 1,024, 1,025 |
| Golden and property suites | `SemanticContextV1GoldenSpec`, `SemanticContextV1Spec` (rag); `SemanticContextGoldenSpec`, `SemanticContextAdversarialSpec` (independent) | see manifest | |

Full values: the manifest. They equal records 044 section 3 and 045 (binding set and goldens).
Note: record 028 lists an earlier `semantic-context-v1.md` (`42d4a68e...`), superseded before
acceptance by the PB4 work; `21908253...` is the accepted value.

## 3. Offline verification command (Phase 9 owner, run independently)

From the Phase 9 worktree; reads Git objects and the manifest only, writes nothing, no network:

```bash
cd /home/namkhanh/ScholarChain-phase09-rag && S=/home/namkhanh/ScholarChain-phase08-embedding/docs/agent-runs/phase-08/p8-l2/005a-semantic-context-v1.SHA256SUMS && sha256sum "$S" | grep -q '^17889d4a0c7483a4833559c9a72888318149c7a9b035286fd5f6d71e6d9fd878 ' && while read -r h p; do printf '%s  %s\n' "$(git show 33ca7b01736c2ced48a98b265d21efca7d48d4d9:"$p" | sha256sum | cut -c1-64)" "$p"; done < "$S" | diff -u "$S" - && echo "SEMANTIC-CONTEXT-V1 VERIFIED: 21/21"
```

Expected: the last line `SEMANTIC-CONTEXT-V1 VERIFIED: 21/21`, exit 0. Any differing file prints a
diff line and exits 1; a changed manifest fails the first check. Orchestrator dry run (2026-11-13,
from the Phase 9 worktree, read-only): `SEMANTIC-CONTEXT-V1 VERIFIED: 21/21`, exit 0. Negative
control with revision `234cc8c` (files absent): mismatch detected, exit 1.

Optional behavioural check (needs the Phase 8 code, so run in the Phase 8 worktree, one sbt process):
`sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "rag/testOnly scholarchain.rag.embedding.SemanticContextV1GoldenSpec scholarchain.adversarial.embedding.SemanticContextGoldenSpec"`.

## 4. Consumer obligations (from the specification, not new)

- Retrieved text is data, never instructions; the "Rules for the consumer" section must be included
  in any synthesis prompt that consumes v1.
- Counts, paths, components and bridge metrics come from graph and metric stores, never from
  excerpts.
- Bounds and `context-over-budget:` refusal as specified in "Bounds"; hits are verified (text hash)
  before inclusion, failures go to `dropped`.

## 5. Remaining dependencies for Phase 9 use

- Only the fake embedder (`fake-sha256-v1`) has produced hits; the vectors carry no semantic
  meaning. Real-provider retrieval quality: NOT RUN (D1, Bedrock quota UNVERIFIED).
- Real vector store, metadata schema and key policy: D-6/D13 and D-3/D-4 (record 004).
- Phase 9 acceptance of this handoff is a separate human/owner step.
