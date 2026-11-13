# Record 022: R3 code-reviewer re-check (S4 repairs; record 019) — read-only

Reviewer: code-reviewer (same instance as R2). Work order: record 021. Received 2026-11-13.
Section 1 is verbatim. **A verdict on proposal text is not human approval, adoption, or authorization.**

## 1. Reviewer report (verbatim)

```text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: R3, Phase 7B (record 021). Read-only re-check of the repairs for R5-1 to R5-4:
- S4 (records 018 and 020): modules/storage/UPSTREAM-VALIDATION.md.
- Record 019: addendum 1 to record 007.
I authored none of the reviewed work. Build variant: no Scala source changed; the S4 change is documentation only.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none
TEST RESULTS: none run. No test is needed for S4:
- No test reads UPSTREAM-VALIDATION.md. `StorageDocGoldenSpec` reads only STORAGE.md (`StorageDocGoldenSpec.scala:22`), and nothing under tests/** references the file.
- Record 015's full `check` therefore still covers every tested file.

VALIDATION RESULTS:
- I checked every file:line reference in UPSTREAM-VALIDATION.md against the working tree: the full list, not a sample.
  - The 138 references in `gates/S4/verify_refs.py` (anchors and test names), which I re-read in this session and in R2.
  - Every reference the script does not cover:
    - `BulkLoad.scala:383`, `:453`, `:455-467`
    - `VectorLoader.scala:39`, `:41`, `:149`
    - `ConfigModel.scala:52-59`
    - `VectorIndex.scala:50-56`, `:157-170`
    - `LoadValidation.scala:36-71`
    - `LoadProvenanceSpec:38-45`
    - `NeptuneAdversarialSpec:162` and `:35-115`
    - `build.sbt:201`
  - All are accurate.
- I could not recompute hashes, because I run nothing. What I could check is consistent:
  - Record 020's before-hash `b13dada8…` equals line 3 of record 015's `pre-check.sha256`.
  - Its after-hash `a0d5f1ea…` equals `gates/S4/s4-files.sha256`.
  - The file grew from 189 to 191 lines, which fits exactly the five reported hunks.
  - The orchestrator observed `sha256sum -c` in record 020 §2 showing that only UPSTREAM-VALIDATION.md changed. I rely on that observation; I did not re-run it.

VERDICT (delta, now including S4): APPROVE
- R5-1 is fixed:
  - `:59` now cites `BulkLoad.scala:383` and `:453` (`def prepare`, `def load`).
  - `:82` now cites `:455-467`, which runs from `case Left(problems) =>` to the closing `)`.
  - The caveat at `:41-42` now names the final working tree and warns that later edits can move lines.
  - `:115` now separates the `baseline` value (`NeptuneAdversarialSpec:162`) from its row builders (`:35-115`). The builders have no `producerRunId`.
- R5-2 is fixed:
  - `:127` describes core `VectorIndexes` as five configurable name slots (`ConfigModel.scala:52-59`), mapped by `fromCore` (`VectorIndex.scala:157-170`).
  - `:128` labels the five `-v1` strings "PROPOSAL, storage-local; not a published contract" (`VectorIndex.scala:50-56`, written as `logicalIndex` at `VectorLoader.scala:149`).
  - No other storage-local shape is presented as published.
- My R2 findings on code and tests stand: no code or test changes are needed.
- R6-1 (Low, below) does not block approval.

VERDICT (proposal set, records 007 + 019): REQUEST_CHANGES
- The content of R5-3 and R5-4 is fixed correctly against the code.
- But the replacement instructions in record 019 point at the wrong bullets in record 007 (R6-2, R6-3). Read literally, the amended text loses rules and keeps the inaccuracies 019 was written to remove.
- This verdict judges the proposal text only. It is not human approval, not adoption, and not authorization to implement.

=== Record 019 checked against the code ===
Accurate:
- `datasetSnapshotNodeId` hashes exactly `(source.wire, snapshot)` (`StableIds.scala:222-231`), and the row is `nodeId`, `snapshot`, `source` (`LoadFiles.scala:521-531`). So the row is a function of its ID.
- Every other loaded class carries `runId`: Researcher, Work, AuthorMention, TextChunk (`LoadFiles.scala:540`), and every relationship (`LoadValidation.RequiredRelationshipProperties`, `:70-71`). So DatasetSnapshot is today's only run-less identity node.
- Exempting DatasetSnapshot does not bring back R4-2 or R4-3: no template traverses DatasetSnapshot or DERIVED_FROM (`QueryTemplates.scala:63, 84, 101, 121-122, 135`).
- D-1 citations: `RunManifest.scala:9`, `RunPublication.scala:33-35`, `:180-192`, `LogicalNames.scala:6-13`, `58-63`, `118-120`.
- The two remaining conventions (zone vocabulary and per-zone prefix) and options (i) and (ii) correctly describe R5-4.

FINDINGS

R6-1 | Low (non-blocking) | /home/namkhanh/ScholarChain-phase07-storage/modules/storage/UPSTREAM-VALIDATION.md:10-12
- Defect: the header still points consumers to record 007 as "current text, unreviewed". Record 007 has since been reviewed (record 017, REQUEST_CHANGES) and amended by record 019.
- Failure input: a Phase 6 or Phase 8 producer reads record 007 alone and acts on the Option A guard and D-1 key text that record 019 replaces.
- Impact: consumers are pointed at stale proposal text. No behavior impact.
- Fix: cite "record 007 as amended by record 019 (under review)" at the next storage-engineer touch of the file.
- Owner: storage-engineer.

R6-2 | Medium | /home/namkhanh/ScholarChain-phase07-storage/docs/agent-runs/phase-07/phase-7b/019-decision-proposals-revision-4-addendum-1.md:15-28
- Defect: 019 says "Replace Option A's first two bullets". In record 007, Option A's first two bullets are:
  - `007:25`, "Every Neptune element and every vector belongs to exactly one load run, as today."
  - `007:26`, "A run that has written data is resumed under the same run ID until it is PUBLISHED, never replaced."
- The old guard bullet is the third one (`007:27-29`). Applied literally, the amendment:
  1. leaves the old guard in place beside the new one. The old guard has no run-less exemption and reads IDs "through `GraphReadPort` or the run's manifests", which is the R5-3 defect;
  2. deletes the resume-until-PUBLISHED rule at `007:26`;
  3. drops "and every vector" from the ownership statement.
- Failure input: a reader or implementer applies 019 to 007 as written. The amended Option A then has two conflicting guards, one of which refuses every disjoint run over a shared snapshot, and has no never-replaced rule.
- Impact: the recommended option is ambiguous. The fix for R5-3 is undone by the surviving bullet.
- Fix: name the target passages by line or quoted text, for example "replace bullets `007:25` and `007:27-29`; keep `007:26`". Restate the vector clause.
- Owner: orchestrator (proposal text).

R6-3 | Medium | /home/namkhanh/ScholarChain-phase07-storage/docs/agent-runs/phase-07/phase-7b/019-decision-proposals-revision-4-addendum-1.md:47-48
- Defect: 019 replaces D-1 item 1's "second sub-bullet ('With a full `relativeKey` … does not have to become a core contract') and third sub-bullet". In record 007:
  - the quoted text is the FIRST sub-bullet (`007:75`);
  - the second sub-bullet is the spark-engineer emission bullet (`007:76-77`);
  - the third sub-bullet is "Supporting-work resolution goes through the lineage entry and verifies the checksum." (`007:78`).
- Under either reading the amendment goes wrong:
  - By position: the overstated sentence that R5-4 targets (`007:75`) survives and contradicts the new text.
  - By quote: the spark bullet is duplicated.
  - Either way: the resolve-and-verify-checksum step at `007:78` is deleted, and nothing in 019 restates it.
- Failure input: applying 019 to 007 produces a D-1 that says lineage entries are emitted but never says that resolution goes through them and verifies the checksum.
- Impact: a load-bearing integrity step of D-1 is dropped, or the R5-4 inaccuracy is kept.
- Fix: replace `007:75-77` and keep `007:78`, or restate it.
- Owner: orchestrator (proposal text).

R6-4 | Low | /home/namkhanh/ScholarChain-phase07-storage/docs/agent-runs/phase-07/phase-7b/019-decision-proposals-revision-4-addendum-1.md:23-25
- Defect: "The ID list comes from the earlier runs' S3 load manifests and staged files, listed by run" has three problems.
  - (a) Listing is not complete. `ObjectStorePort.list` returns at most `MaxListKeys` = 1000 keys and has no continuation (`ObjectStore.scala:34-41`). Enumerating every earlier run is neither bounded nor complete. 007's word "bounded" is lost.
  - (b) Staged does not mean loaded. A run can stage every file and still load nothing: a permanent job failure leaves its files staged and every file Rejected (`NeptuneLoaderSpec:117-132`). Manifests therefore count elements that are not "already in the graph", and would refuse legitimate runs.
  - (c) The list is unnecessary. Every run-owned element carries `runId`, so a `GraphReadPort` lookup of each ID in the new plan (bounded by the plan) decides overlap. 019 itself says that lookup works (`:24-25`). The text does not say which mechanism is authoritative.
- Failure input: run R1 stages its files, then fails permanently with nothing loaded. Under the manifest rule, a later disjoint-intent run R2 that reuses any ID of R1 is refused, although the graph holds none of R1's elements.
- Impact: an over-broad refusal, and an implementation that does not scale with the number of runs.
- Fix: make the per-ID graph lookup authoritative for run-owned elements, and keep manifests for diagnostics only.
- Owner: orchestrator (proposal text). If adopted: storage-engineer.

R6-5 | Low | /home/namkhanh/ScholarChain-phase07-storage/docs/agent-runs/phase-07/phase-7b/019-decision-proposals-revision-4-addendum-1.md:57-59
- Defect: option (i) publishes in core "the zone names and the rule 'keys are relative to the zone prefix'". It does not publish the prefix VALUES or the zone-to-bucket mapping:
  - core `StorageConfig` has only four buckets (`ConfigModel.scala:36-42`);
  - per-zone prefixes are a storage caller's parameter (`LogicalNames.scala:122-130`);
  - semantic-context maps to `ragBucket`;
  - reports and logs have no core bucket.
- Failure input: spark-engineer writes a graph artifact under the `graph` zone with an empty prefix while the storage caller configures prefix `p7`. The zone-relative key then resolves to `graphBucket/p7/<key>`, and resolution reports "evidence object missing".
- Impact: option (i) as worded is still not enough for a `core212`-only producer.
- Fix: include the per-zone prefix values (or a fixed rule) and the zone-to-bucket mapping in the shared contract.
- Owner: orchestrator (proposal text). If adopted: domain-engineer (both variants).

Facts noted for PD-7B-2 (record 020 §3; not in scope; the judgment is the human's):
- The blocked `VectorKeys.key` text matches the same `*.key` token rule as PD-7B-1 (`guard-dangerous.sh:128, 209-215`).
- docs/agents.md, "Writes outside the project", says subagents are blocked there. That matches the blocked scratchpad Write.
- I read `VectorLoader.scala:39` (`object VectorKeys`) and `:41` (`def key(`), the two references the script dropped. Both are correct.

ASSUMPTIONS:
- "The tree after S4" is the final Phase 7B tree.
- Source files cited by UPSTREAM-VALIDATION.md are unchanged since R2. Every cited line I re-read matched.
RISKS: the line references in UPSTREAM-VALIDATION.md go stale on any later edit to a cited file. The check script in `gates/S4/` lets them be re-checked.
MANUAL ACTION REQUIRED: the orchestrator revises record 019, or issues addendum 2, for R6-2 to R6-5. R6-1 is optional, for the next storage-engineer touch of the file.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE:
- Delta: the human acceptance gate. Nothing in the code, tests or docs blocks it.
- Proposal set: corrected supersession text, then a code-reviewer check, then human review. No implementation is authorized.
```

## 2. Orchestrator check

- R6-4 confirmed:
  - `ObjectStorePort.list` returns "at most `maxKeys` keys", with `MaxListKeys = 1000` and no continuation
    (`ObjectStore.scala:34-41`).
- R6-5 confirmed:
  - core `StorageConfig` has `rawBucket`, `curatedBucket`, `graphBucket`, `ragBucket` and `dynamoDb` only;
  - `ZoneMap.fromCoreStorageConfig` takes caller `prefixes` plus `reports` and `logs` locations.
- R6-2 and R6-3 confirmed by reading record 007.
- Response: instead of a second patch, record 023 is a self-contained revision 5. It replaces records 007
  and 019 as the current proposal text, and both stay archived unchanged.
- R6-1 is routed to storage-engineer (record 024), so the handoff cites record 023.
