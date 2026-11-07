# 4J-B: final review (APPROVE), gate results and handoff (orchestrator)

**Authority:** `18`, items 1-4. **Stop point:** the reviewed 4J-B handoff.

## 1. Governing design pin

| Package | Pin file | SHA-256 | Covers |
|---|---|---|---|
| 4J-A design | `gates/4j-a/design-package.sha256` | `4a4ca3084c3addddb71dd23fa125674ad59028a15812454e2dbfde102a81ce39` | records `10`-`17` |
| 4J-B delta text | `gates/4j-b/delta-package.sha256` | `8bda4cdef7a10fcbb11ba6d5ac416fd9b1b83307bb2256700d28e17fb732f849` | `18`-`21`; `19` as corrected by `20`, approved in `21` |

**The human decisions** are in `18`: H-A, H-B and H-C approved; H-D withdrawn.

## 2. Expectation hashes (frozen before implementation; `22`)

**Pin list:** `gates/4j-b/expectations.frozen.sha256`, SHA-256 `1f72c28e4dd6b31686d818e2714c2aeb43628ec88a204d6d3113d63bebd4d009`.

| File | SHA-256 |
|---|---|
| `tests/adversarial/hadoop/tools/expected_graph_export.py` | `78a782955d5e658ba6dde44151debeea868b0f0d0b6b24053526ac69d0e15e18` |
| `tests/adversarial/hadoop/src/test/resources/graph-export/graph-export.synthetic.xml` | `5362b1add3bb1d71e6ad6c2768eeb7cd850bfa1a7fff3646724005f6d0eec4b9` |
| `tests/adversarial/hadoop/src/test/resources/expected/graph-export.expected.json` | `9a3ddcf66d6abe01e8986222c608a4a6144aebe4e7805a0d026642a69e6090d4` |
| `tests/contracts/tools/gen_graph_export_vectors.py` | `d632229696191182c6c8334c92e326d5bdd6cf21464aa096731fdf035fd6daab` |
| `tests/contracts/src/test/resources/contracts/graph-export-vectors.independent.json` | `a63c0bc99dde3cf9691741016e7297bc02652150e45861fab114fd5b5e1cdaaf` |

**Hand counts:** every derived value matched its hand value for S2, S1, the synthetic input and the seed fixture, so there was no discrepancy to resolve.

## 3. Implementation hashes (`gates/4j-b/delta-4j-b.sha256`: the 8-file delta, 8 of 8 OK at handoff)

| File | Owner | SHA-256 |
|---|---|---|
| `modules/core/src/main/scala/scholarchain/domain/GraphExport.scala` | domain-engineer | `a52c5e772198156e9e518c7c1abc4c189384cb82b164a425fa92a88aea909e9c` |
| `modules/core/src/test/scala/scholarchain/domain/GraphExportSpec.scala` | domain-engineer | `c718c9520849e5d2a374c9c251da414cb9048156d51df7b73ca6ce884df1774e` |
| `tests/contracts/src/test/scala/scholarchain/contracts/GraphExportContractSpec.scala` | test-engineer | `70c6224b318f0b54ab574cc11cd8c038e5f7a40c927193cc2599b8a2f1b50c9c` |

The other five files of the delta are the frozen files in §2.

**What changed in the contract:**
- **New:** schema version `graph-export-manifest-v1`, in a separate `GraphExportContracts` registry.
- **Unchanged:** no change to any existing record. `DomainContracts` stays at 20, which both specs pin.
- **Not added:** no new stable-ID formula.

## 4. Gate results (all OBSERVED; each sbt run alone, G-1)

| Gate | Result | Evidence |
|---|---|---|
| Generators `--check` (expected tool; vector generator) | exit 0, 0. 13 cross-checks; 161 vectors | `gates/4j-b/te1/`, `te2/` |
| `core`/`core212` `GraphExportSpec` | 177/177 in **each** variant: 161 vectors + 1 count + 15 feature tests | `gates/4j-b/domain/focused.*` |
| `core/test`, `core212/test` | 1663/1663 each, 0 failed | `gates/4j-b/domain/full.*` |
| `contractTests` `GraphExportContractSpec` | 170/170 | `gates/4j-b/te2/focused.*` |
| `contractTests/test` | 912/912 | `gates/4j-b/te2/full.*` |
| **`sbt check`** on the pinned 4J-B tree (`tree.4j-b.sha256`, 459 files) | **exit 0, 0 `*** FAILED`**. contractTests 912, core 1663, core212 1663, hadoop 1569, sparkAnalytics 5, all Passed. **Canceled 1:** the 4J-0 permission test, which is **not live AccessDenied coverage**. Tree pins 459/459 before and after. The marker was refreshed at `2026-11-06T19:08:17.092743189Z` | `gates/4j-b/check/` |

**No gate failed, so there was no failing output to preserve.**

**Gate script:** `gates/4j-b/run-check-4jb.sh`.

**One false G-1 refusal is recorded.** An inline `pgrep` matched the orchestrator's own shell command, because the command text contained the pattern. The gate was rerun from the script file, which does not match itself. No sbt was running.

## 5. Final review (code-reviewer, work order 4J-B-REVIEW-FINAL): **APPROVE**

**Report contract:** STATUS: COMPLETE; FILES CREATED: none, FILES MODIFIED: none; no command run; no forbidden path read.

**The reviewer confirmed:**
- **Spec conformance:** the content/run split, pinned constants, `WireEnum`, the validator inside decode, the S-2 count rule and exact sums, the B-4 `[*]` semantics, strict tree masking, the unsigned-UTF-8 sort, the empty digest, the streaming builder, and the separate registry.
- **domain-engineer's discretionary choices** (a)-(d) contradict no vector.
- **No A-1 to A-18 assumption is rejected, so no re-freeze is needed.**
- **Independence:** the generators and the contract spec are independent of the Scala code.
- **Scala 2.12:** nothing fragile.
- **Test strength** is adequate, apart from F1.
- **Scope:** exactly the 8 delta files.

**Findings and dispositions:**

| # | Severity | Finding | Disposition |
|---|---|---|---|
| F1 | LOW | A **signed-byte** sort regression would pass every vector and feature test. The trap lines first differ at EF against F0, where signed and unsigned order agree. The current code is correct (`GraphExport.scala:1180-1189`) | **Carried, before 4J-F.** A domain-engineer feature test where the first differing byte is ASCII against ≥0x80 (for example "Sort Trap ~" against "Sort Trap é"), asserting `compareBytes`, `canonicalLines` and the builder order. Optionally, a test-engineer vector under a new freeze record. **The existing freeze is unchanged.** It is not done in 4J-B, because it would change the reviewed delta after its gate |
| F2 | INFO | `manifestRefused` asserts `Left` only | Mitigated by the single-rule generator mutations. No change |
| F3 | INFO | Three assumptions are interpretations: A-2 (no "duplicates" field), A-9 (`mentionId` expanded to 5 paths), A-3 (plain strings, while core is stricter) | **Accepted by code-reviewer and recorded here.** The condition for re-freezing in `22` is not triggered |
| F4 | INFO | `files` order is not validated, so two valid manifests of one run may differ in their `run` text | **Carried to 4J-C:** J09 writes `files` in ascending unsigned-UTF-8 path order |
| F5 | INFO | Core has not yet recomputed the full-table masked digests in `graph-export.expected.json`. Renderer parity for non-ASCII rows (NFD, CJK, Greek) is untested | **Carried to 4J-E:** the three-way digest check (`12` §7.4) |
| F6 | INFO | `.claude/**` is unverifiable by the reviewer | **Checked by the orchestrator:** `git status --porcelain --untracked-files=all -- .claude` is empty. The only change is the ignored test marker, refreshed by `sbt check` |

## 6. Items carried forward

**To 4J-C (hadoop-engineer):**
- `19` S-1, S-4, S-5 and S-7, with E2 and E3 of `20`;
- `17` M1, L1 and L4, as settled by `19` S-8;
- F4;
- the reviewer's assumption about the outcome fields (`19:130`).

**To 4J-D (spark-engineer):** `19` S-3.

**To 4J-E (test-engineer):** `19` S-6 with E1 of `20`; F5; the `17` I1 notes.

**Before 4J-F:** F1.

**The residuals of H-C,** carried as the human ordered in `18`:
1. **Spark's manifest trust:** the manifest is unsigned.
2. **The unverified masked digest on the Spark side.**
3. **The in-memory sort limit:** 64 MiB of listed export bytes; heap use is a multiple of that (R-4J-A-1).
4. **Upstream refusals leave no run-directory record.**

The other H-C items in `17` §4 and `16` C-11 still apply. **The 100k run needs a separate scalability decision.**

## 7. State at this handoff (OBSERVED)

- HEAD is `c356db28efa23894bf61fb4f7a0a6973a3db1968`, with 0 staged.
- The accepted 4J-0 delta matches 32 of 32 pins (`gates/delta.gate.sha256`), unstaged.
- The 4J-B delta is 8 untracked files, matching 8 of 8 pins.
- The 626 excluded files are unchanged.
- `.claude/**` has no tracked or untracked change.

**Not done in this order:**
- no J09 Hadoop implementation;
- no Spark fixture generation;
- no 100k run;
- no network, dataset-cache traversal, acquisition, AWS or Terraform apply;
- no cleanup, staging, commit or push.

**Process notes:**
- **test-engineer's 4J-B-TE-2 evidence** was written to the session scratchpad, then copied to `gates/4j-b/te2/`. The order asked for `modules/hadoop/target/…`, which conflicted with its own ban on `modules/**` and with the agent's `tests/**`-only write rule. That was an error in the orchestrator's order.
- **The PostToolUse formatter hook** reformatted new files on write. Every hash above is of the final, tested bytes.

## 8. Next authorized decision point

**The human decides whether to authorize 4J-C:** hadoop-engineer implements J09 (`GraphExportPipeline`, the J09 gate additions, the job, `JOBS.md`) and produces the pinned S2 and S1 fixture runs. It works under the governing design (§1) and the items carried to 4J-C (§6), against the frozen expectations (§2). The F1 sort test is due before 4J-F.
