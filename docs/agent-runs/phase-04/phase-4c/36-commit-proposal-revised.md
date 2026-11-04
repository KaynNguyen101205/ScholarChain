# Phase 4C commit proposal, revised (orchestrator)

**This supersedes `33-commit-proposal.md`, which is kept unchanged.** The new records come from the order `34`, recorded in `35`.

The exact path list is `36-commit-allowlist.txt`. SHA-256 values are in `36-commit-inventory.sha256`, which covers every allowlisted path except itself. Its own hash is reported separately, at staging.

## 1. Scope

| Category | Paths | Basis |
|---|---|---|
| The approved set of `33` (`33-commit-allowlist.txt`, `26ab4208…985a2c`): implementation 56, planning 7, evidence through `29` 413, records `30` to `33` 6 | **482** | `33` §1 and §2, unchanged |
| New: `34-staging-authorization-order.txt`, `35-external-review-and-evidence-decision.md` | 2 | `34`, `35` |
| New: `36-commit-proposal-revised.md`, `36-commit-allowlist.txt`, `36-commit-inventory.sha256` | 3 | This set |
| **Total** | **487** | 10 modified tracked files, 477 new files, 0 deleted |

The `36` allowlist is the `33` allowlist plus exactly those 5 paths. Exclusions are unchanged from `33` §3:
- the two `.pyc` caches;
- every `target/` tree, `.variants/`, `.bsp/` and the marker;
- Hadoop `.crc` sidecars;
- the six empty root trees;
- the session scratchpad.

## 2. Whitespace

The measurement is unchanged from `33` §4. The human approved keeping the **150 lines in the 12 listed evidence logs** (`35` §2).

The approval covers only those logs. Implementation and tests have 0 findings, and the new records `34` to `36` are checked at staging. `git diff --cached --check` is expected to exit non-zero, and its findings must fall only in the 12 approved logs.

## 3. Proposed commit message

```text
phase-04: add accepted 4C OpenAlex source normalization (J02 slice)

Add source-identifier-assertion-v1 and source-association-v1 to core
for both build variants, with stable assertion and association IDs,
OpenAlex entity-ID validation and lexical identifier normalization.
Existing schemas, codecs and DomainContracts are unchanged.

Add J02 SourceNormalizeJob for OpenAlex in modules/hadoop: bounded
line-aligned JSONL framing, the field rules and closed reject reasons
of the frozen design, field tallies within the counter budget,
source-run-completion-v1 with commit, withdrawal and truthful
revocation reporting, and PublicationGate.openSource. The DBLP
pipeline's code and serialized outputs are unchanged.

Add independent contract vectors and adversarial regressions, and
record the 4C planning, design reviews, gates, OpenAlex demonstration,
DBLP preservation comparison, dispositions, external review and human
acceptance. Only the OpenAlex local slice is accepted; full J02,
Phase 4, G1 and G2 remain open.

Preserve captured evidence byte-for-byte. The human approved keeping
150 trailing-whitespace lines in 12 captured evidence logs, 6 of them
in historical 4B2 copies; git diff --cached --check reports them and
is not reported as passing. Implementation and test files have none.

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
```

## 4. Staging

```text
GIT_LITERAL_PATHSPECS=1 git add --pathspec-from-file=docs/agent-runs/phase-04/phase-4c/36-commit-allowlist.txt
```

Verify the following after staging:
- the staged set equals the allowlist, with 10 modified, 477 added and 0 deleted;
- every staged blob matches the inventory;
- the staged inventory blob matches its separately reported hash;
- the `.pyc` files remain unstaged;
- every `--check` finding belongs to the 12 approved logs.
