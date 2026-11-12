# Record 592: screened commit proposal P6: the researcher-resolution-v1 acceptance delta (human order 556 §2). FOR HUMAN REVIEW: nothing is staged or committed

**Parent:** the P5 commit (record 586). P6 is the "additional behavioral delta, returned separately" that order 556 §2 asks for. It must land after P5, because its files are the working-tree successors of P5's A17 bytes.

## 1. Allowlist: 52 paths

`commit-p6/allowlist.txt`; blob sha256 in `commit-p6/inventory.sha256` (current working-tree bytes; it does not pin itself).

| Group | Paths |
|---|---|
| Policy | `researcher-resolution-v1.md` → d537eacd… (status edit only, relative to P5's cf75487f…) |
| P5 files with acceptance edits | 11: `JOBS.md` (hunks of records 568 and 588); hadoop `DecisionRunGate`, `ResolutionPipeline`, `ResolutionPublication` (comments only), `ResolutionAcceptanceSpec`, `ResolutionPipelineSpec`; spark `ResolutionReader` (scaladoc), `ResolutionReaderSpec`; tests/contracts tool, vectors and binding spec |
| Other acceptance code and tests | 8: hadoop `ResolutionAcceptance.scala` (ACC), `ResolutionChainFixture`, `ResolutionGateSpec`, `ResolutionRunnerSpec`; spark `ResolutionAcceptance.scala` (ACC), `ResolutionAcceptanceSpec`, `ResolutionRunFixture`, `SyntheticResolutionAcceptance` (scaladoc) |
| New fixtures | 5: three DRAFT policy fixtures (cf75487f…) in hadoop, spark and tests/contracts test resources; two `DraftPolicyFixture.scala` |
| Evidence | 24: the acceptance record; 556, 557, 559, 561, 562, 568 (+ diff), 569, 573 (+ diff), 574, 580 (+ diff, log summary), 581, 583, 584, 588 (+ diff, log summary), 589, 591; this record |
| Sidecars | 3: `allowlist.txt`, `inventory.sha256`, `commit-message.txt` |

**Not in P6:**
- the ER scoring, LLM-adjudication and evaluation DRAFTs, and `prompts/**` (§3 work in progress, a later proposal);
- `tests/datasets/**` (dataset-b2 proposal, record 563);
- the full sbt logs (6.5 MB each; untracked, hashes in the summaries);
- `pool/`;
- `modules/hadoop/target/**`.

## 2. Gate of record

`588-sbt-check.summary.txt` covers the full log 26ac3d8d… of `sbt check` at 2026-11-11T18:35Z, on the working tree whose sbt-compiled content is exactly HEAD + P5 + P6:
- exit 0, 769 s;
- `checkScalaBoundary` clean;
- markTestRun all Passed: contractTests 2,210, core 2,526, core212 2,526, hadoop 2,249, sparkAnalytics 181.

At that time `modules/entity-resolution/src` had no files; `prompts/**`, `datasets/**` and the policy DRAFTs are not compiled by sbt.

**Reviews:** 583 APPROVE (findings fixed under order 584) and 591 APPROVE. Two NITs are deferred to hadoop's next touch: `JOBS.md:1647`/`1989` wording, and an S4 assertion.

## 3. Content screens

Orchestrator, over all 51 non-inventory paths:

| Check | Result |
|---|---|
| Pool and package membership IDs (200) | 0 |
| Secrets | 0 |
| ORCID, OpenAlex W/A, DOI or email values not already in HEAD | 0 (the commit attribution address is excluded) |
| CR | 0 |
| > 1 MiB | 1: the SYNTHETIC vectors JSON, already tracked |
| Trailing whitespace | 85 lines, only in the four pinned evidence diffs: 568 (41), 573 (20), 580 (17), 588 (7) |

## 4. Open human decision carried by this delta

**SD-13.** Under Production, a SYNTHETIC-evidence resolution run commits (hadoop) and is READ (spark). The public-run test commits such a run into git-ignored `target/` on every test run. Until SD-13 is decided, consumers must check `evidenceClass`.

## 5. Procedure, once approved (after P5; not run)

1. `git add` the 52 allowlisted paths. Because P5 is already committed, the working-tree bytes are exactly the P6 bytes.
2. Verify the staged names equal the allowlist and the staged blobs equal `inventory.sha256`.
3. Commit with `commit-p6/commit-message.txt`; verify the parent is the P5 commit, the blobs, the message and an empty index.

No push.
