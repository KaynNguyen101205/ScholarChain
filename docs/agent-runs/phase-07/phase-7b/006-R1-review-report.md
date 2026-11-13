# Record 006: R1 code-reviewer verdict on records 026 and 029 (read-only)

Reviewer: code-reviewer (fresh instance for Phase 7B; read-only, no commands). Work order: record 005.
Received 2026-11-13. Section 1 is the reviewer's report verbatim. Section 2 is the orchestrator's check.

**The verdict judges the accuracy and implementability of proposal text only. It is not human approval,
owner adoption, or authorization to implement anything.**

## 1. Reviewer report (verbatim)

```text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: R1, Phase 7B (record 005): a read-only review of decision proposals in record 026 (revision 2) and record 029 (amendment 3), checked against the Phase 7A code at HEAD e0fb89f
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none
TEST RESULTS: none run. Storage results cited below are LOCAL FIXTURE RESULTS. AWS RESULTS: NOT RUN.
VALIDATION RESULTS: I checked every finding below against the files in /home/namkhanh/ScholarChain-phase07-storage at the lines given.

VERDICT: REQUEST_CHANGES

This verdict covers only whether the proposals are accurate, consistent and implementable as written. It is not human approval, not owner adoption and not authorization to implement.

The central premise of record 029 is false for 4 of the 5 loaded node classes. The proposal set also leaves three things open: double counting across published runs, a gating gap in the work-mentions template, and part of the D-1 lineage chain that is not implementable as written. Several statements are accurate:
- D-1's pointer length: about 192 characters, under both core `Limits.MaxTokenLength` 512 (`Validation.scala:31`, applied at `GraphRecords.scala:103`) and `PathRules` 512.
- D-1 correctly says `PathRules` rejects `?` and `&` (`LogicalNames.scala:30-51`).
- D-6's test counts (VectorValidationSpec 9, VectorFilterSpec 5, VectorLoaderSpec 13).
- The model-change refusal under one index.
- D-4's record-003 quotations.

FINDINGS

R4-1 | High | Record 029, D-3 amendment, "Nodes: run-independent shared reference data … An identical node in a later run is a no-op"
Code: `modules/storage/src/main/scala/scholarchain/storage/neptune/LoadFiles.scala`.
- Researcher (469-480): `policyVersion`, `sourceEvidence` (through `common`, 376-381), `producerRunId` (383-384), `displayName` (474) and `snapshot` = the load's snapshot (477).
- Work (481-494): `producerRunId` (485), `snapshot` = the load's snapshot (488) and `title` (491).
- AuthorMention (510-516): `policyVersion`, `sourceEvidence`, `producerRunId` and `resolution` (514), which directly depends on the policy.
- TextChunk (536-545): `windowStartYear` and `windowEndYear` taken from the load window (543-544), although `chk1` has no window input (`StableIds.scala:235-262`).
- Only DatasetSnapshot (521-531: `nodeId`, `snapshot`, `source`) fits the premise.

Failure scenario: R1 loads under policy P1 and is published. R2 loads under P2 with the same snapshot and window. R2's AuthorMention row for the same `mnt1:` ID carries `policyVersion=P2`, maybe a different `resolution`, and a new `producerRunId`.
- The fake refuses it with "exists with different content" (`BulkLoad.scala:140-149`).
- Read-back verification compares every property (`BulkLoad.scala:414-425`).
- Record 003 says that with `updateSingleCardinalityProperties` FALSE, a new value on an existing ID is an error.

Leaving run fields out of storage's own comparison does not change what the loader stores or rejects. `producerRunId` also differs whenever the producer reran.
Impact: the amendment does not achieve its goal. A second run under a new policy still fails on every shared Researcher, Work and AuthorMention node. Node files load first, and with `failOnError` the data loaded up to the error stays.
Owner: orchestrator for the proposal text. If adopted, storage-engineer implements it: node rows would keep only attributes fixed by the ID, and policy-, run-, window- and snapshot-dependent attributes would move to run-owned relationships. spark-engineer and entity-resolution-engineer should be consulted if the shape of the node export changes.

R4-2 | High | Record 029, "Gating is applied through relationships … an unpublished run exposes at most bare node identities"
Code: `modules/storage/src/main/scala/scholarchain/storage/neptune/QueryTemplates.scala`.
- `work-mentions` (118-130) looks up nodes by the `workId` property. It returns `m.resolution` and `m.position`, and it gates on `m.runId` (124).
- Under 029, nodes have no load run, so the only run column of this template disappears. The runtime rule (`QueryTemplates.scala:48-51`; `STORAGE.md:1224-1229`) is then left with nothing to gate on.
- The `OPTIONAL MATCH (m)-[:RESOLVES_TO]->(r)` does not return the relationship's run. With P1 published and P2 unpublished, one mention has two `RESOLVES_TO` relationships (different `ge1`, because the ID includes the policy), and both `researcherId` values come back ungated.
- Node properties are not bare identities: `displayName`, `title`, `rawName`, `resolution` and `textPointer` are all on nodes.
- Every template applies `LIMIT` before the runtime gate (lines 71, 107, 126, 139). Rows from other runs therefore take result slots. This is the Neptune version of N5, and it gets worse when more runs share one graph.

Impact: unpublished data from another policy leaks into answers, or the runtime drops every mention row.
Record 029's Impact list leaves out `QueryTemplates.scala`, `QueryTemplatesSpec` and the `query-examples.json` golden, and it says nothing about rag-engineer, who consumes the templates.
Owner: orchestrator. If adopted: storage-engineer, with rag-engineer as consumer.

R4-3 | High | Record 026 D-3 combined with record 029: two published runs can both expose COAUTHORED_WITH for one pair and window
Code: `StableIds.scala:145-169` (`ce1` includes the policy); `QueryTemplates.scala:63-71` (`collaborators-in-window` filters by window only and returns no `policyVersion`); `QueryTemplates.scala:101-107` (paths).
Failure scenario: runs under P1 and P2 for the same window are both published.
- `collaborators-in-window` returns two rows with the same `collaboratorId`, and both pass `PublishedRuns`. Any aggregation counts `jointPublicationCount` twice.
- `collaboration-path` can build paths that mix P1 and P2 edges, and every value in `edgeRunIds` is a published run.

Today this cannot happen only by accident: R2 is rejected at its node files, which sort before the relationship files (`LoadFiles.scala:661`; `STORAGE.md:1123`). Record 029 removes that accidental barrier and adds nothing in its place.
D-4's "pinned serving run" covers vectors only. Nothing similar exists for Neptune, and the templates explicitly do not filter by run (`QueryTemplates.scala:48-51`).

RESUME is not a source of double counting. Weights are property values, not increments, and relationship IDs are explicit. The only remaining risk is the unverified identical-row no-op, which the proposals already state.
Impact: over-counted collaboration weights in answers, and mixed-policy evidence paths.
Owner: orchestrator. Options: a serving-run or policy parameter in every template, or a rule of one published run per window. Implemented by storage-engineer, with rag-engineer as consumer.

R4-4 | Medium | Record 029, "new identities for a new policy/window (relationships)"; record 026 D-3, "new policy or window → new `ce1`"
Code: `StableIds.scala:172-200` (`ge1` = edge class, from, to, policy, sourceEvidence: no window); `LoadFiles.scala:359-371, 556`.
Failure scenario: R1 (window 2020-2022) is published. R2 uses the same policy with window 2021-2023 and includes work W (2021) by researcher X with the same authorship records.
- AUTHORED gets an identical `ge1`. The runs differ, so it is Rejected (`BulkLoad.scala:155-166`).
- The same happens to RESOLVES_TO, DERIVED_FROM and SUPPORTED_BY.
- A refreshed snapshot or a corrected producer rerun under the same policy and window gets an identical `ce1` as well. No route exists except destructive cleanup.

Impact: the claimed way out for new windows works only for COAUTHORED_WITH.
Owner: orchestrator.

R4-5 | Medium | Record 029, "Node rows carry `producerRunId` (lineage)"; also the gap wording "every node carries `runId`"
Code:
- `LoadFiles.scala:521-547`: TextChunk carries no `producerRunId`, and DatasetSnapshot carries neither run field (confirmed at `STORAGE.md:865-870`).
- TextChunk's `textPointer` is a run-less artifact pointer (`GraphAndVectorFixture.scala:27`), which "a reader resolves … through one published run" (`ArtifactKeys.scala:7-10`).

Failure scenario: under 029 a TextChunk has no run of any kind, so its text pointer cannot be tied to the run whose bytes it means. This brings back N1 for chunks.
The claim that "every node carries `runId`" (029 Gap, repeated from R3-7) is also wrong for DatasetSnapshot.
Owner: orchestrator. If adopted: storage-engineer, with rag-engineer for the chunk lineage.

R4-6 | Medium | Record 026 D-1, "Proposed" lineage triple `{producerRunId, artifactId, contentChecksum}`, and "who publishes what"
Code:
- `ArtifactKeys.scala:57-62`: an object key needs `schemaRevision` and `fileName`, and the triple has neither.
- Resolving the triple would therefore mean opening the producer run's manifest through `S3RunReader.open` (`RunPublication.scala:292-328`). That requires the producer run to have published `_COMPLETE.json` and a `storage-run-manifest-v1` manifest in storage's own key layout (`ArtifactKeys.scala:64-66`). Those contracts are local to storage.
- `sparkAnalytics` can depend only on `core212` (CLAUDE.md), so spark-engineer cannot use storage's publisher.

D-1 also does not say whether the producer run must itself be published. Today `S3RunPublisher.verify` checks only that an evidence object exists and that its checksum matches (`RunPublication.scala:180-192`), so the bytes of an abandoned producer run could be pinned.
An existing mechanism already pins bytes across runs: `EvidenceRef(zone, relativeKey, contentChecksum)` (`RunPublication.scala:33-35`), which publication verifies. D-1 does not mention it.
Impact: D-1 cannot be implemented as written, and its Impact list misses the key-layout and manifest contract. That contract would have to move to core (domain-engineer, both variants), or the lineage entry would have to carry a full `relativeKey`.
Owner: orchestrator. If adopted: domain-engineer, spark-engineer and storage-engineer.

R4-7 | Medium | Record 026 D-1, "so `_PUBLISHED.json` pins the exact producer bytes"
Code:
- `CrossStore.scala:74-87`: the pointer holds `planHash` and `ledgerContentHash`, not the manifest checksum.
- `STORAGE.md:389-390` defines `planHash` as the manifest checksum, but only the test harness sets it that way (`StageHarness.scala:198`).
- `CrossStorePublisher.publish` (`CrossStore.scala:108-277`) never compares `planHash` with the manifest the S3 stage wrote.

Failure scenario: the S3 stage publishes a manifest whose lineage differs from the plan that was hashed into the ledger. The run is still published, and `_PUBLISHED.json` "pins" a hash nobody checked.
The R3-8 extension in 029 exposes only the run, so it does not close this gap. The S3 `StageLoader` would also need to expose its manifest checksum, and the publisher would need to compare it.
Owner: orchestrator. If adopted: storage-engineer.

R4-8 | Low | Record 029, D-1 amendment (R3-8), "expose the run its plan names"
Code:
- `VectorLoader.scala:13-24, 177`: every `VectorDocument` carries its own `runId`, and `load` does not check that they agree.
- The DynamoDB stage writes items attributed to producer runs (EntityLinkCache and EvidenceBundle, per D-2).

For these stages "the run its plan names" is not defined. Without a rule that every document equals the ledger run, a vector stage can carry other runs and still pass the new check.
Owner: orchestrator. If adopted: storage-engineer.

R4-9 | Medium | Record 026 D-5 (and record 022 D-5)
(a) "Keep CLASSIC as a refusal path" misdescribes the code. CLASSIC is an accepted declared mode (`VectorIndex.scala:36-44`), and only `$startsWith` is refused under it (`VectorFilter.scala:136-143`). The replay harness defaults to CLASSIC (`StageHarness.scala:14`), and the fake models CLASSIC post-filtering (`VectorStore.scala:264-267`). Refusing CLASSIC would therefore be new behavior with test changes. Record 026 also says "unchanged from record 022" but drops 022's line "tests use CLASSIC".
(b) "Create the vector bucket new so it is ENHANCED": record 003 says the indexes in buckets created on or after 2026-09-30 are ENHANCED. That is a consequence of the creation date, not a setting. Record 003 also:
- names no API parameter that sets or reports the mode (see its CreateIndex row);
- lists the future bucket's mode as an unverified assumption.

The code never checks the mode. It only records a caller declaration (`declaredMode`, `VectorLoader.scala:157`). Terraform can therefore record the intent and the creation date, not a verified mode.
(c) Indexes are created by the loader (`VectorLoader.scala:201-225`), not by Terraform. Only the bucket is infra-engineer's.
Owner: orchestrator. If adopted: infra-engineer and storage-engineer.

R4-10 | Low | Record 026 D-4, "`$eq` on a single pinned serving run … `$in` over published runs"
Code: `PublishedRuns.scala:9-11` offers only `isPublished(runId)`. `RunLedgerStore` has no way to list runs (`RunLedger.scala:211-354`: create, transition, read, stages).
- No implemented artifact records which run is the serving run. Who pins it, and where, is unspecified.
- `$in` would need a list of published runs, and no such list exists.
- Vector keys have no policy or run (`VectorLoader.scala:41-55`), so `$in` can only mix runs whose key sets are disjoint, for example different windows.

D-4 marks the `$in` constraint counting and array length as unverified. That marking is correct.
Owner: orchestrator. If adopted: storage-engineer, with rag-engineer.

R4-11 | Low | Record 026 D-3 and record 029, vectors "new index version"
This route agrees with the code:
- The binding pins the model for each index name (`VectorLoader.scala:135-161`).
- A different binding rejects the whole load (`VectorLoader.scala:340-359`).
- `classify` rejects a stored vector from another model (`VectorLoader.scala:234-244`).
- So a model change under the same index is refused before any put.

Gaps:
- The "version" is a physical name from core `VectorIndexes` (`VectorIndex.scala:160-170`), while `VectorIndexKind.logicalName` is fixed at `-v1` (`VectorIndex.scala:50-56`). A v2 index's binding would still say `logicalIndex: researcher-profile-v1`.
- Nothing records which index version serves which run or policy.
- Every run that re-embeds existing keys (new policy or new snapshot) needs a new configuration value for every affected index.

Owner: orchestrator.

R4-12 | Low | Record 026 D-6
Consistent with docs/agents.md, which gives storage-engineer `modules/storage/**` with no phase limit, and with `HANDOFFS.md:60-74`.
However, publishing `storage-vector-adapter-v1` with "key format, metadata schema and filterability" as canonical:
- conflicts with HANDOFFS P8-4 and P8-7, whose gates still say "`rag-engineer` accepts" (`HANDOFFS.md:50, 53`);
- conflicts with D-2 and D-4, which change the schema first: `runId` is non-filterable today (`VectorMetadata.scala:59-67`) and would become a filterable `loadRunId`.

Revision 026 also drops 022's rag-engineer consumer from Impact, and does not name build-engineer for the `build.sbt` merge (`HANDOFFS.md:68-69`).
Owner: orchestrator.

R4-13 | Low | Record 029, header: "D-2, D-4, D-5, D-6 unchanged"
Record 029 does not say which parts of 026 D-3 it replaces:
- 026 D-3's rationale ("one owner run per element", which "keeps D-4 correct") now holds only for relationships and vectors.
- 026 D-3's Impact ("spark and rag unaffected") becomes false because of R4-2.
- D-2's rule ("never a bare `runId`", `loadRunId` "everywhere both apply") now excludes nodes, but 029 does not say so.

On R3-7 and R3-8 as worded in record 028: 029 addresses the node part of R3-7, but it repeats R3-7's DatasetSnapshot inaccuracy and stretches "window" to `ge1` (R4-4). It addresses R3-8 as worded, but the change is under-specified (R4-8).
Owner: orchestrator.

STATEMENTS THAT DEPEND ON UNVERIFIED AWS BEHAVIOR
- That re-inserting an identical Neptune row is a no-op (D-3, 029; `STORAGE.md:1119-1123`). Node sharing depends on it entirely.
- What RESUME does with the rows of a partly loaded, failed file. Record 003 covers only which files are reprocessed.
- The mode of a newly created vector bucket. Record 003 lists it as an unverified assumption, and there is no API to read it back.
- That ENHANCED pre-filtering returns K matches for a run filter. Record 003 says only "pre-filtering".
- How many constraints one `$in` counts as, and any limit on its array length (D-4 already marks this).
- Whether the engine supports any added run or policy parameters in the templates (`STORAGE.md:1220-1222`).

ASSUMPTIONS
- `RuntimeTables.scala` is mid-edit by the concurrent storage-engineer (the QuerySession TTL check is now at lines 219-232 and 342-375). D-2's citations `:356` and `:483` were not re-checked against HEAD. The current matches sit at 406 and 533, a steady +50 offset, which is consistent with the TTL insertion.
- `LoadFiles.scala`, `QueryTemplates.scala`, `CrossStore.scala`, `RunPublication.scala` and the vector sources read as consistent with STORAGE.md, and I took them to be the HEAD content.
- I read no other checkout.

RISKS: If 029 is adopted as written, a second-policy run either still fails on shared nodes (R4-1), or, once that is fixed alone, double-counts weights and leaks ungated mention data (R4-2, R4-3).
MANUAL ACTION REQUIRED: The human decides on D-1 to D-6 after the orchestrator revises 026 and 029.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The orchestrator revises the proposal text for R4-1 to R4-13, then it goes to human review. No implementation is authorized.
```

## 2. Orchestrator check (factual)

Checked against the committed blobs (`git show HEAD:<path>`), not the files storage-engineer is editing:

| Finding | Check | Result |
|---|---|---|
| R4-1 | `LoadFiles.scala` node builders at HEAD: Researcher adds `common(run, policy, …)` (`policyVersion`, `runId`, `sourceEvidence`), `producerRunId`, `displayName`, `identityBasis`, `snapshot`; Work adds `producerRunId`, `runId`, `snapshot`, `title`, `year`; AuthorMention adds `common`, `producerRunId`, `resolution`, `rawName`; TextChunk adds `runId`, `windowStartYear`, `windowEndYear`; DatasetSnapshot has `nodeId`, `snapshot`, `source` only | Confirmed |
| R4-2 | `QueryTemplates.workMentions` returns `m.runId` only; `OPTIONAL MATCH (m)-[:RESOLVES_TO]->(r)` returns no relationship run; every template ends with `LIMIT` and STORAGE "RUN VISIBILITY" says no template filters by run | Confirmed |
| R4-3 | `collaboratorsInWindow` filters on window only, returns `c.runId`, no `policyVersion`; `coauthorEdgeId` takes window and `policyVersion` | Confirmed |
| R4-4 | `graphEdgeId` hashes `edgeClass, from, to, policyVersion, sourceEvidence`, no window | Confirmed |
| R4-9(a) | `IndexMode` has `Classic` and `Enhanced`, documented as caller-declared; `StageHarness` `Backends(vectorMode = IndexMode.Classic)` | Confirmed |

The other findings were not independently re-derived; they are taken as the reviewer's verified statements.
The reviewer's note that `RuntimeTables.scala` was mid-edit matches the concurrent S1 order (record 004); none of
R4-1..R4-13 depends on that file.

Consequence: records 026 and 029 stay unchanged as archived. The successor proposal text is record 007.
None of this is a decision.
