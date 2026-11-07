# 4J-B: independent expected values and contract/digest vectors, frozen before implementation (test-engineer 4J-B-TE-1; orchestrator-verified)

**Report contract:**
- STATUS: COMPLETE.
- FILES CREATED: 5 new files under `tests/**`, plus ignored logs.
- FILES MODIFIED: none. No `modules/**` source, no Scala, no sbt.

**Evidence:** `gates/4j-b/te1/`.

## Frozen hashes (`gates/4j-b/expectations.frozen.sha256`, SHA-256 `1f72c28e…d009`)

The orchestrator re-ran `sha256sum -c`: 5 of 5 OK.

| File | SHA-256 |
|---|---|
| `tests/adversarial/hadoop/tools/expected_graph_export.py` | `78a782955d5e658ba6dde44151debeea868b0f0d0b6b24053526ac69d0e15e18` |
| `tests/adversarial/hadoop/src/test/resources/graph-export/graph-export.synthetic.xml` | `5362b1add3bb1d71e6ad6c2768eeb7cd850bfa1a7fff3646724005f6d0eec4b9` |
| `tests/adversarial/hadoop/src/test/resources/expected/graph-export.expected.json` | `9a3ddcf66d6abe01e8986222c608a4a6144aebe4e7805a0d026642a69e6090d4` |
| `tests/contracts/tools/gen_graph_export_vectors.py` | `d632229696191182c6c8334c92e326d5bdd6cf21464aa096731fdf035fd6daab` |
| `tests/contracts/src/test/resources/contracts/graph-export-vectors.independent.json` | `a63c0bc99dde3cf9691741016e7297bc02652150e45861fab114fd5b5e1cdaaf` |

These are frozen **before** any `modules/core` graph-export code. At this point `git status` shows no new `modules/core` file.

## Checks (OBSERVED; the orchestrator re-ran both `--check` modes: exit 0)

**The expected tool, `--check`:** "identical (2 files); 13 cross-checks passed". The cross-checks cover:
- the mention-ID formula against `id-vectors.independent.json`;
- the S1 sidecar (40 records);
- S1 against `dblp-types-raw.expected.json`: 40 decisions, 32 works field by field, 11 counters;
- the S2 sidecar;
- the S2 hand counts (`DblpTrackedInputsAdversarialSpec.scala:15-18`);
- the identifier-demo DBLP side;
- the `12` §3.4 ChenHW17 trace;
- the seed counters;
- **the seed C-7 assertion:** two distinct Alpha mention IDs, each with `sourceAuthorIds` `["9999-9999-9999-0001"]`, and no pair between them;
- **the hand-count rule:** all quantities agree, for S2 (24), S1 (32), synthetic (19) and seed (21);
- the masking self-checks.

**`--format-proof`:** exit 0. It reproduces every recorded works, mentions, teams, authorships and pairs line byte for byte in 3 tracked runs: the required phase-4f `baseline/fixture-r1`, plus two supplementary v2 runs.

**The vector generator, `--check`:** exit 0. 161 vectors: `manifestValid` 8, `manifestRefused` 99, `mask` 28, `partition` 26. These include the `19` S-2 wrapped partition sum and a negative `bytes`, the zero-author vacuous mask (`14` B-4), and the UTF-8/UTF-16 sort trap (`14` B-10).

**Independence:** neither tool contains `modules/`, and both import only the standard library.

**Disclosure:** two bugs in the agent's own tools were fixed before the freeze. One was the pair-order comparison in the trace check; the other, two no-op path mutations caught by the generator's self-check. **Neither was a data discrepancy.**

## Hand-count comparison: every row agrees

| Input | Works | Mentions | Teams | Pairs | Histogram | Isolated | Zero-author | Null (w/a/p) |
|---|---|---|---|---|---|---|---|---|
| S2 | 10 | 25 | 10 | 38 | {1:5, 2:1, 3:2, 5:1, 7:1} | 5 | 0 | none |
| S1 | 32 | 43 | 32 | 239 | {0:15, 1:13, 2:2, 4:1, 22:1} | 13 | 15 | 3/0/0 |
| Synthetic | 8 | 21 | 8 | 71 | {0:2, 1:2, 2:2, 3:1, 12:1} | 2 | 2 | 3/13/66 |
| Seed | 6 | 12 | 6 | 7 | {1:1, 2:4, 3:1} | 1 | 0 | 1/2/1 |

**Per year:** every year of the S2 list (`12` §7.1) and of the S1 table (`14` B-2.1) agrees.

## Pinned RunIds and snapshots (recorded in the expected file; policy `dblp-slice-v2`, export policy `graph-export-v1`)

| Input | Snapshot | Evidence class | Upstream RunId | J09 RunId |
|---|---|---|---|---|
| S2 | `2026-10-03` | REAL_RESERIALIZED | `run-0000000000000000000000004a020d01` | `run-0000000000000000000000004a020e01` |
| S1 | `2026-10-03-raw-s1` | REAL_RAW_EXTRACT | `run-0000000000000000000000004a010d01` | `run-0000000000000000000000004a010e01` |
| Synthetic | `graph-export-synthetic` | SYNTHETIC | `run-0000000000000000000000004a0a0d01` | `run-0000000000000000000000004a0a0e01` |
| Seed | `fixture-synthetic` | SYNTHETIC | `run-0000000000000000000000004a0b0d01` | `run-0000000000000000000000004a0b0e01` |

The alternate attempt suffix `02` gives the determinism variant (a) RunIds.

## Manifest encoding assumptions A-1 to A-18 (the generator's interpretation of `12` §4.1; they define the vectors)

| ID | Assumption |
|---|---|
| A-1 | Top level is exactly `schemaVersion`, `content`, `run`. Compact canonical text. Key order alone is never a refusal |
| A-2 | The six §3.2 counts are direct `content` fields, after `tables` and before `nonIdentityFields` |
| A-3 | Pinned constants: `level` MENTION, `source` DBLP, `matchDecisions` NONE, `partitionColumn` year, `nullPartitionValue`, `maskToken` |
| A-4 | Table entry order: `name`, `recordSchemaVersion`, `rowUnit`, `rowCount`, `maskedPaths`, `maskedDigest`, `partitions` |
| A-5 | A partition value is the bare `YYYY` or the null token. Strictly ascending. Each partition `rowCount` ≥ 1 |
| A-6 | `works` and `teams` partition lists are identical. `authorships` and `pairs` are subsets of `works` |
| A-7 | The validated identities: `workNodeCount` = works = teams; `mentionNodeCount` = `authoredEdgeCount` = authorships; `mentionPairEdgeCount` = pairs |
| A-8 | The count rule is 0..2^53, with exact sums |
| A-9 | `nonIdentityFields` is an array of `{paths, label}`, a pinned constant. Labels are `12` §3.3 verbatim. The `mentionId` entry lists 5 paths |
| A-10 | `run` field order. `producingCommit` is 40 lowercase hex. `jobCompletionSha256s` is an object keyed by job name |
| A-11 | Digests are `sha256:` + 64 lowercase hex |
| A-12 | A RunId is `run-` + 32 lowercase hex |
| A-13 | A `files` entry is `{table, path, bytes, sha256}`, with path `<table>/year=<v>/part-r-NNNNN`. The path rules are as listed in the report |
| A-14 | `run.provenance` is provenance-v1, with the stated values |
| A-15 | An empty table: `rowCount` 0, `partitions` `[]`, the empty digest |
| A-16 | The builder takes already-masked lines. The digest function sorts |
| A-17 | The `run` sections of valid vectors are illustrative |
| A-18 | `Left` mask vectors assert only `Left` |

**If domain-engineer or code-reviewer rejects any of A-1 to A-18,** the vectors and the expected file's `manifestContent` must be regenerated and re-frozen. A new freeze record is required before any dependent code is accepted. **Row lines and masked digests do not depend on A-1 to A-18.**

**Inferred risks carried:**
- The masked digests assume `WireJson.render` reproduces the row codecs' compact bytes.
- Unicode folding is assumed to match between Python `unicodedata` and JDK 17 for the characters used.
