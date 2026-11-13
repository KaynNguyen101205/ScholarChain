# Record 874: final pre-push audit (rev 8) on HEAD `12139b5`, and preservation check (human order record 805 item 4)

Paths, categories, counts and digests only. The tools and outputs are in `pool/`, which is never staged.

## Audit

**Tool and inputs**

| Item | Value |
|---|---|
| Tool | `push_audit.py` rev 8, `210f7943…0ed5f` (code review 873: APPROVE) |
| Dispositions | 69 line dispositions, 0 blob dispositions, `4e05b3924ff8284186b0bc0c5bb34497fe01c55639c002ed46a4d427408d0990` |
| Output | `pool/push-audit-r8-12139b5.json`, `f8bd749b6de4a5fb652cd30a581a85014d1193b46a714205e9f0949742ea41a9` |
| Upstream | `origin/main` `234cc8c` |
| HEAD | `12139b5` |

**Scope.** 30 commits, 1,506 blobs, 1,322 added or renamed names, 916 protected values. Every outgoing blob was scanned, including non-text ones. Every outgoing commit message was scanned.

**Result: BLOCK_PUSH (exit 4).** One path blocks, for PROTECTED_VALUE: `datasets/sampling-policy/openalex-venue-year-v1.json`. This is the DRAFT venue-year sampling policy added by local commit `c31f9bc`. Five of its exclusion entries name held-out works. The orchestrator left it uncleared, because clearing it is the human's decision.

**Raw hits and dispositions**

| Category | Paths hit | Disposition |
|---|---|---|
| CREDENTIAL | 18 | All triaged as false positives and cleared by line disposition. No credential was found. |
| PROTECTED_VALUE | 5 | 2 lines already on `origin/main`, cleared with a command transcript as evidence (record 861). 2 sbt check output lines that repeat a test name already on `origin/main`, also cleared. 1 path left blocking. |
| REVIEW_COUNT_FINAL | 3 | All accurate published figures, cleared by line disposition. |
| All other categories | 0 | — |

The 69 dispositions appear as 9,722 applied entries, every one listed in the output. No protected value appears in a path name, and the commit messages produced no findings.

**Informational (not blocking)**

| Category | Paths |
|---|---|
| REVIEW_COUNT_HISTORICAL | 292, all under `docs/agent-runs/**` |
| REVIEW_STATEMENT_FINAL | 3 |
| RETURN_HEADER_MENTION | 6 |

**Coverage of the order 805 item 4 categories**

| Category | Finding |
|---|---|
| Private return data | None |
| Per-pair human labels or notes | None |
| Credentials | None |
| Misleading final review counts | None. The flagged final-document count rows are accurate published figures. Historical progress records are reported separately from final claims. |
| Protected identifiers | The one blocking path above |

**Residual false negatives.** These are listed for the human in records 864, 870, 871 and 873:

- content inside zip, 7z, zstd, parquet and PDF streams;
- nested compression;
- content beyond 64 MiB;
- a corrupt block inside a 64 KiB chunk (J-1);
- UTF-16 or UTF-32 text without a BOM;
- credential values under 12 characters, without a digit, or containing a placeholder word;
- names with other suffixes;
- multi-line secrets;
- generic typed declarations;
- refs other than HEAD.

This record is committed after the audit ran, as commit C20 (records 873–875). The orchestrator reran the audit on that final HEAD and reports the result in the return message.

## Preservation (order 805: "Keep the first held-out report and freeze intact")

`sha256sum -c` was run against the baseline `modules/entity-resolution/target/wo728-freeze/preservation-768-before.txt` (35 lines: 33 file hashes and 1 worktree line). All 33 files are OK. They cover:

- the published report (md and json);
- the freeze manifest;
- the evaluator inputs, including the frozen jar;
- the private run artifacts;
- the committed real J10 and J11 runs.

The C4 detached worktree is still at `32b660f38778eeee5d4fcd7b6451cae38a1f0eb9` and is clean (0 porcelain lines). No gold path is in the baseline, and none was opened.
