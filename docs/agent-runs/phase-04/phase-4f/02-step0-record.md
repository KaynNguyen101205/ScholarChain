# 4F step 0: orchestrator record (observed)

## Base

- **Repository state:** HEAD `0bd448ce672f10fbc9d10fda92fd6f8ec089eac8` on `main`, with an empty index. The only untracked paths are `next-slice-4f/` and this directory.
- **Base snapshot:** `base.pre.sha256`, 449 paths, taken with `tools/gate-hash.sh`. Its path set is the 4E set plus the tracked `datasets/` tree. The ignored `datasets/cache/` is never listed, because `git ls-files` excludes ignored files.
- **Pin report:** `base.pin-4b1.txt` holds the same 3 lines as in 4D and 4E.

## Comparator v2 (order condition 4)

**Tool:** `tools/compare-regression-runs-v2.py`, derived from the 4E comparator.
- **Label normalization:** `dblp-slice-v1` is normalized to `dblp-slice-v2` only at enumerated metadata fields.
  - `LINE_FIELDS` cover 10 output kinds, such as `provenance.policyVersion`, `authors[].provenance.policyVersion`, `originPolicyVersion` and `observation.originPolicyVersion`.
  - `JSON_FIELDS` cover 4 files: `policyVersion` and `upstreams[].policyVersion`.
  - The fields were found by scanning the 4E outputs for the label: it occurs in 14 field paths, and never in non-JSON content.
  - Both trees are normalized symmetrically, so a field may keep `v1` in both.
- **Per-line checks:**
  - after the normalization, the parsed structures must be equal;
  - the raw bytes must be of equal length;
  - they may differ only inside `"dblp-slice-v1"`/`"dblp-slice-v2"` value spans;
  - the number of such spans must equal the number of enumerated fields that are `v1` in the baseline and `v2` in the after tree.
- **No global text replacement.**
- **Hash chains** are verified **in each tree separately**:
  - every `job-completion.json` `files[]` and `inputs[]` hash;
  - every `jobs[].completionSha256`;
  - every upstream `runCompletionSha256`, `jobCompletionSha256(s)` and `runOutcomeSha256`;
  - every Hadoop `.crc` sidecar (zlib CRC32 per 512-byte chunk).

  A hash field verified in both trees is masked across trees. Any other hash must be equal.
- **Counters:** a counter present only in the after tree must be listed in `--allowed-new-counters`. Every shared counter must be equal.
- **J02 runs** stay byte-identical (`--byte-identical-runs`).
- A precondition was observed first: all 1,130 JSON lines and files in the 4E trees round-trip byte-exactly through `json.dumps(..., separators=(",",":"), ensure_ascii=False)`.

**Self-test:** `tools/selftest-compare-v2.py`, run on copies of the 4E baseline `real-r1`, `openalex-r1` and `identifier-r1`, in unique directories under `modules/hadoop/target/4f/`. Copies of the outputs are in `gates/selftest-compare-v2/`.

| Attempt | Result |
|---|---|
| `selftest-compare-v2` | Crashed in T1: the case copies lacked `openalex-r1`, which the identifier run binds. Only T0's output exists (not copied). A fixed copy set was then used |
| `-2` | 7 of 8 as expected. **T0 was UNEXPECTED (3 problems):** normalization was applied to the baseline only, so identical `v1` JSON files were flagged. The tool was changed to normalize both trees symmetrically |
| `-3` | Run after an edit script aborted on a docstring anchor, so the tool was unchanged. Same result as `-2`; kept for the record |
| **`-4`** | **8 of 8 as expected, "selftest PASSED", exit 0** |

The cases in `-4` and their results:
- T0, an identical copy: 0 problems.
- T1, a simulated `v2` with every hash chain and `.crc` recomputed: 0 problems.
- T2, a changed title character: detected as content.
- T3, the label text inside a title in both trees, which a global replace would hide: detected.
- T4, a changed part without its listing updated: 8 problems, covering the files binding, the `.crc`, the downstream input bindings and the content.
- T5, a wrong identifier upstream `runCompletionSha256`: detected as a broken binding.
- T6, a new counter that is not allowed: detected.
- T6b, the same counter allowed: 0 problems.

**Limit:** both self-test trees keep the label `baseline` inside recorded paths, so the label-in-path mask is exercised by the real baseline and after runs, not by the self-test.

## P3 baseline, before any 4F edit

The runs used `tools/regression-runs.sh baseline` and `tools/candidate-demo.sh demo-baseline`, both on the base tree:

| Run set | Result |
|---|---|
| `modules/hadoop/target/4f/baseline` | DBLP real-r1/r2 and fixture-r1/r2, J02 openalex-r1/r2, identifier-r1/r2: all exit 0. Bracket `identical=yes`, snapshot `adaade3c…`. Its pre snapshot is byte-identical to `base.pre.sha256` |
| `modules/hadoop/target/4f/demo-baseline` | Fresh DBLP, J02 and identifier runs, then candidate-a, candidate-a-r1 and candidate-b, using the tracked `tests/adversarial/hadoop/expected/configs/demo-{a,b}.conf`: all exit 0, bracket identical (same snapshot) |
| Environment | `repo-root` and `/tmp/hadoop` listings unchanged for both |
| Comparator v2 self-compare of the baseline | 262 files, 48 verified upstream bindings, 0 problems |

The baseline trees stay in the ignored `modules/hadoop/target/4f/`. They are copied into this directory's `raw/` at the end of step 1b.

## Tool hashes

```text
4463521b6b7aac4fcea47e42ebc6c1cdd1fa228a4928c58841e66346f1eeb6c5  tools/candidate-demo.sh
53b22a75fef1837f699616c3caac186946d5f875cf6fb74a2cb51db167bf2e92  tools/compare-regression-runs-v2.py
65f60ab455d912e91c8b410a29aab6996cd46c21fe73d0e7023aea4a3a3a8cf8  tools/gate-hash.sh
2fdc5f0aabb6a609a168033b7f24a6d8f20b98cc90b7322fd86ac00ea515f759  tools/regression-runs.sh
888be93ddc667c624d1d216db766dbd1be5f2364b1c4ded8e94d3f96bce627c7  tools/selftest-compare-v2.py
```

**Correction of the planning record:** `next-slice-4f/09-reconciliation-correction.md` records the human's condition 5. OpenAlex, Crossref and ORCID are three additional candidate datasets. A replacement source is needed only if one of them stays unavailable.
