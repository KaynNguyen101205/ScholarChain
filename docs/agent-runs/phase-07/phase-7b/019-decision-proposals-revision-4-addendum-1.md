# Record 019: addendum 1 to record 007 (decision proposals revision 4), for R5-3 and R5-4

Orchestrator proposal text for human review. **Not a decision, not adoption, not authorization to
implement.** Record 007 stays unchanged as archived. This addendum replaces only the passages named below.
The current proposal text is record 007 as amended by this record. It has not been reviewed.

## Amendment to D-3 (R5-3): run-less identity nodes

Replace record 007 D-3 "Facts at HEAD" first bullet's last sentence with:

> Only DatasetSnapshot is fully determined by its ID: `datasetSnapshotNodeId(source, snapshot)`
> (`LoadFiles.scala:461`), and its row is `nodeId`, `snapshot`, `source` (`:521-531`). It carries no
> run, policy or window field. Its `snapshot` and `source` values are functions of the ID.

Replace Option A's first two bullets with:

> - Every Neptune element whose row carries a run field (`runId`) belongs to exactly one load run, as today.
>   **Run-less identity nodes** are those whose ID determines every property of the row; today the only one
>   is DatasetSnapshot. They are shared by every run that emits them, as today. A later run re-emitting
>   the identical row relies on the unverified identical-row no-op, which the AWS suite must confirm.
> - New: before staging, refuse a load whose run-owned element IDs (every class except run-less identity
>   nodes) overlap the IDs of any other run already in the graph.
>   - The ID list comes from the earlier runs' S3 load manifests and staged files, listed by run.
>   - `GraphReadPort` cannot report an element's owner for a run-less node. For run-owned elements it
>     can confirm presence and `runId` by ID.
>   - A run-less identity node in the plan is checked for equal content instead, by an ID lookup and
>     property comparison. A difference is a refusal.
>   - The refusal happens before any file is staged or loaded.

Consequence, replacing Option A's "Limit" bullet:

> Option A gives no multi-policy or multi-window history in one graph for **run-owned** elements. A new
> policy, window or snapshot over the same researchers, works or mentions means cleanup or a new graph.
> Runs over disjoint researchers and works of the same snapshot are allowed, because they share only the
> DatasetSnapshot node.

Adding a node class later: each new class must be declared run-owned (it carries `runId`) or run-less
(every property is a function of its ID). The guard's classification list is part of the Option A
implementation, with tests for both kinds.

## Amendment to D-1 item 1 (R5-4): what is still a shared contract

Replace record 007 D-1 "Facts at HEAD" second bullet's citation with: `EvidenceRef(zone, relativeKey,
contentChecksum)` (defined at `RunManifest.scala:9`; built by `evidenceRefTo` at `RunPublication.scala:33-35`;
verified at publication, `RunPublication.scala:180-192`).

Replace record 007 D-1 item 1's second sub-bullet ("With a full `relativeKey` … does not have to become a
core contract") and third sub-bullet with:

> - A full `relativeKey` removes the need for core to define storage's `artifact/schema=/run=/file` key
>   layout. Two storage-local conventions remain, and the producer must share them:
>   - (a) the zone vocabulary: `LogicalZone` wire names (`LogicalNames.scala:6-13`);
>   - (b) the key base: storage resolves `EvidenceRef` as `ArtifactKeys.ref(zones, zone, relativeKey)`
>     (`RunPublication.scala:180-181`), relative to a configured per-zone prefix
>     (`LogicalNames.scala:58-63, 118-120`).
> - Two ways to settle this. The human picks one.
>   - (i) **Shared zone contract.** domain-engineer publishes the zone names and the rule "keys are
>     relative to the zone prefix" in core, in both `core` and `core212`. spark-engineer then emits
>     zone-relative keys.
>   - (ii) **Bucket-qualified key.** The lineage entry carries `{producerRunId, bucket, key,
>     contentChecksum}`. Storage needs a resolver for absolute references, and a bucket allowlist from
>     configuration.
>   - Recommended: (i). It reuses the existing `EvidenceRef` path. With (ii), storage would accept
>     arbitrary bucket references, which widens the read surface and needs an allowlist decision.
> - spark-engineer (Scala 2.12, `core212` only) emits the key and SHA-256 of each artifact it produces.
>   No storage code dependency is needed in either option. Option (i) does need the core contract above.

Owners if adopted, replacing record 007 D-1's owner list:
- domain-engineer: the zone contract, option (i), both variants.
- spark-engineer: emits keys and checksums.
- storage-engineer: manifest lineage, resolver, `StageLoader`, publisher checks.
- rag-engineer: cites the entries.

## Unchanged

All other text of record 007 stands: D-2 note, D-4, D-5, D-6, the status of R3-7 and R3-8, and the
unverified AWS dependencies.
