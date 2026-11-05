# 4G-C0: baselines and the strict comparator (orchestrator, observed)

## Starting verification (order `20`)

These SHA-256 values match the values recorded in `19`, `17` §13 and `07`:
- design `16` `b1da49d2…2499`, `17` `e06c167b…9979`, `18` `cfdf38c2…3290`;
- samples: part-01 `0835aa50…28ea`, meta `1af57d81…a132`, provenance `0d931f36…ef2f`;
- the capture script `28b848f1…` and transport `6feee7b0…`.

HEAD is `f529c2b`, with 0 staged.

## Tools (`phase-4g/tools/`; hashes in `gates/c0/tools.sha256`)

**`regression-runs.sh` and `candidate-demo.sh`** are 4G copies of the 4F tools, with:
- the paths `modules/hadoop/target/4g/<label>`;
- base `f529c2b`;
- run IDs with prefix `run-49…`.

**A deviation from the derivation, corrected before any run:** a first `run-4g…` prefix was invalid, because a RunId needs 32 lowercase hex characters (Ids.scala:280-290). It was changed to `49`, a prefix no earlier slice uses, and every ID was validated.

**`compare-strict.py`** (`16c61714…51b5`) is derived from `phase-4f/tools/compare-regression-runs-v2.py`:
- `LINE_FIELDS` and `JSON_FIELDS` are empty, so there is **no label normalization**;
- no compressed-counter mask;
- **unclassified files are byte-compared**, not skipped;
- `--fixture-runs`, `--fixture-expected` and `--allowed-new-counters` are refused (exit 2).

Rule A (per-tree hash-chain verification) and the 4F environment masks are kept.

**`selftest-strict.py`** (`509ae67f…96c8`) is the `17` §2-§3 / `18` §3 negative self-test. It applies each edit and then **re-seals the whole chain** of the edited tree.

## Baselines, on the tree before any 4G-C source edit (`gates/c0/`)

| Run set | Result | Bracket |
|---|---|---|
| `regression-runs.sh c0-baseline` | real-r1/r2, fixture-r1/r2, openalex-r1/r2, identifier-r1/r2: **all exit 0** | identical=yes, 494 paths, `3d873b12…0a4c` |
| `candidate-demo.sh c0-demo-baseline` | dblp, source, identifier, candidate-a, candidate-a-r1, candidate-b: **all exit 0** | identical=yes, the same snapshot |

## Strict-comparator negative self-test (`modules/hadoop/target/4g/c0-selftest-1`, outputs in `gates/c0/selftest/`)

**"strict selftest PASSED", exit 0:**

| Case | Edit (tree; re-sealed) | Strict | Rule-A problems | Problems at site | 4F control |
|---|---|---|---|---|---|
| n1 | **baseline** copy: `dblp-slice-v2`→`v1` at real-r1 `DblpExtractJob/works` `provenance.policyVersion` | exit 1: "works/part-r-00000:1: content differs" | 0 | 1 | **exit 0, 0 problems** (the hazard shown) |
| n2 | after copy: real-r1 `run-manifest.json` `policyVersion` | exit 1, at `run-manifest.json` | 0 | 1 | — |
| n3 | after copy: one openalex-r1 J02 line `openalex-slice-v1`→`crossref-slice-v1` | exit 1: the J02 `assertions` part, its `.crc` and job-completion bytes differ (byte-identical run) | 0 | 3 | — |
| n4 | after copy: identifier-r1 `observations` `originPolicyVersion` | exit 1: "observations/part-r-00000:2: content differs" | 0 | 1 | — |
| n5 | after copy: openalex-r1 `run-outcome.json` group `ScholarChainOpenAlex` renamed | exit 1: 39 counter problems at `run-outcome.json` | 0 | 39 | — |
| n6 | **both** copies: an injected unclassified `label-note.json` with differing labels | exit 1: "label-note.json bytes differ (unclassified file)" | 0 | 1 | **exit 0, 0 problems** (the skip shown) |
| positive | identical copies | exit 0, 0 problems | 0 | — | — |

**The strict comparator is cleared for the C5 preservation runs.**
