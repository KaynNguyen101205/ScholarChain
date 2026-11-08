# Order A: J02 ORCID normalizer, APPROVED (orchestrator record; order `17` items 1-3)

**Verdict.** code-reviewer gave APPROVE in the r9 re-review, conditional on the r9 gate. The gate met the condition (`gates/check-j02-r9/check.summary.txt`).

## What was delivered

- **J02 ORCID** (hadoop-engineer, work order 4K-J02-HE-1 and its follow-up), Scala 3 `hadoop` on `core`.
  - **Entry path.** It runs through the normal `SourcePipeline` entry point and its gate.
  - **Input.** The input form is `orcid-works-input-v1`, built by `OrcidWorksInput.line(holder, bodyBytes)`.
  - **Output.** It emits `orcid-work-claim-v1` through the contract helpers. Provenance is ORCID, the snapshot, the holder, the run ID and `orcid-works-slice-v1`.
  - **Rules.**
    - An empty list gives 0 claims and is counted as an unresolved outcome.
    - The iD echo is checked exactly: `/{holder}/work/{put-code}`, plus the holder branch's uri and host (review F1).
    - The input builder refuses text that is not well formed (F2).
    - When nothing is duplicated or conflicting, PUBLISHED_CLAIMS must equal CLAIMS (F5).
  - **No acquisition accounting is restated.** The capture batch record and the manifest keep it.
- **Independent oracle** (test-engineer, 4K-J02-TE-1). It was frozen before J02 existed:
  - tool `727ec3a1…`;
  - expectation `17b02253…`;
  - pin `0676fb29…`.
- **Comparison spec** (4K-J02-TE-2). All 13 fields MATCH, cardinality is 1 record and 1 claim, and the wire prefix, line pattern and provenance structure all match.
  - 4 adversarial tests were re-targeted because ORCID is now supported. Nothing was weakened.
  - **Deviation.** The first 4 sbt runs used JDK 21 without the offline flag. Their logs show no download or resolution lines. The gate-of-record runs used JDK 17 offline.
- **Attribution wording** (dataset-engineer, 4K-ATTR-DSE-9). The wording is set as the human ordered.
  - `16-post-run-handoff.md:134` still quotes the old wording. That record is hash-bound, so this record supersedes its F7 text: the current attribution is the human's wording from order `17`, applied in the manifest, `LICENSES.md` and the samples README.
- **Pair count** (4K-ATTR-DSE-9), rule `orcid-anchor-pairs-v1`: **12** eligible (iD, anchor DOI) pairs in the frozen cohort and **14** in the eligible set, one pair per iD each.
- **Stale text** (4K-DOC-DSE-10, review F3). The "J02 does not exist yet" text was corrected.

**J02 claim records emitted from the registered fixture: exactly 1** (CLAIMS 1, PUBLISHED_CLAIMS 1, 1 `claims` line).

## Gate r9 (`gates/check-j02-r9/`)

- `sbt check`: exit 0, 0 FAILED.
  - contractTests 912, core 1737, core212 1737, hadoop 1802, sparkAnalytics 97.
  - 1 canceled: the known permission test.
- Dataset suite: 1489 OK.
- Validator: STRUCTURAL PASS. The batch is still NOT_EXECUTABLE and CONSUMED.
- Cohort: MATCH.
- `--plan`: shows the consumed refusals.
- Pairs: exit 0.
- Oracle `--check`: OK.
- Pins: expectation pins, registered fixture and sidecar, tree before and after, and fixtures 98/98 are all OK.

**Pins:**
- `gates/tree.4k-package-r9.sha256`;
- `gates/delta-4k-cumulative-r9.sha256`.

## Carried forward

- **R1.** The F1 rules meet a real body for the first time in Order B. A whole-record refusal is possible there, by design.
- **Copies to keep out of any commit.** `gates/j02-te1j/frozen.{bak,v1,v2,v3}.json` and `print*.log` hold the holder iD and the anchor DOI. Like `gates/dse8/replay/`, they are excluded from any commit proposal.
- **Writes outside the repository.** Some subagent files went to the session scratchpad:
  - test-engineer's oracle mutant copies;
  - copies of three tracked dataset files.

  None of them is new private data.
