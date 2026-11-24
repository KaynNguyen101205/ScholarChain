# SP-7 final check, status and handoffs (orchestrator)

Prepared for the owner's acceptance review. **No acceptance has been given.** Staging, commit and push are not authorized. Phase 6 and real integration remain OPEN.

## Final full `sbt check` (run 5)

- **Command:** `cd /home/namkhanh/ScholarChain-phase06 && timeout 9000 sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`.
- **Tree under check:** `38-successor-tree-sp7.sha256` (`57d0ef6a339d24c73839362c0dc78471b3c5699ee24d19be8788eca3aef96989`). The hash was written into the log header before the run, and the tree equalled record 38 again after the run.
- **Result: exit 0.**
  - 0 `*** FAILED` lines, and 0 error or format lines.
  - `checkScalaBoundary: 9 projects, 27 classpaths, clean`.
  - markTestRun:

    | Project | Tests | Result |
    |---|---|---|
    | contractTests | 912 | Passed |
    | core | 1737 | Passed |
    | core212 | 1737 | Passed |
    | hadoop | 1980 | Passed |
    | **sparkAnalytics** | **319** | Passed (238 spark-engineer + 81 test-engineer) |
    | entityResolution, rag, services, storage | 0 | Passed |

- **Log:** `full-check-5.out.txt`, SHA-256 `f0b20675231f5979f5914a7e763c9bdc3cbe864771151bdb861a40e900cbba6b`.
- **Marker:** markTestRun wrote `.claude/.last-test-run` (mtime shown as 20:42:29). It was never written by hand, and no source file is newer than it.
- **Clock anomaly:** the host wall clock stepped forward during the run. Uptime went from "11 days, 35 min" to "1:05", so about 30 minutes really elapsed. The log's wall-clock stamps (17:59 → 22:20) and sbt's "Total time 15671 s" are inflated by the steps; they are not elapsed time. No timestamp was edited.

## Preservation evidence

- **Record 32:** unchanged, SHA-256 `6f676bc324dae0e997d7a1b7c4d2832667805dff527828e02771b4a9e706e7d3`. It stays the pre-SP-7 inventory.
- **Pre-SP-7 archive:** `36-pre-sp7-source-record32.tar` (`ae6624107c184cc8f531d19ea1bd3730e3dbb08ab9f2969822246728f3167afa`), 139 files, verified against record 32.
- **Historical runs 60680–60691:** all 1596 files match the pre-SP-7 baseline (`sp7-logs/old-runs-before.sha256`). All 12 manifests are unchanged and still v0.

## Delta (record 32 → record 38)

- **Modified (spark-engineer):**
  - `modules/spark/src/main/scala/scholarchain/spark/collab/{CollabGraph,CollabModel,CollabOutputs,MentionMapping}.scala`
  - `modules/spark/src/test/scala/scholarchain/spark/collab/{CollabGraphLocalRun,CollabTestSupport,S2EndToEndSpec}.scala`
- **New (spark-engineer):**
  - `modules/spark/src/main/scala/scholarchain/spark/collab/MappingContent.scala`
  - `modules/spark/src/test/scala/scholarchain/spark/collab/MappingContentSpec.scala`
  - `modules/spark/src/test/resources/collab/s2-fixture-mapping-bytevariant.tsv`
- **New (test-engineer):**
  - `tests/adversarial/spark/src/test/scala/scholarchain/adversarial/spark/collab/Te1MappingContentSpec.scala`
- **Unchanged:** `build.sbt`, `.scalafmt.conf`, `modules/core`, all other files.

## Phase 7 handoff

- **Producing revision:** uncommitted successor snapshot `38-successor-tree-sp7.sha256` (`57d0ef6a…6989`) on base `234cc8cc…d8df`. There is no commit.
- **Digest location:**
  - field `inputs.mapping.contentSha256` of a manifest whose `schemaVersion` is `collab-graph-run-manifest-v1` (Spark-local DRAFT);
  - the algorithm is SHA-256, encoded as `sha256:` plus 64 lowercase hex characters;
  - it applies only when `inputs.mapping.contentOrigin` is `TSV_FILE`;
  - for `IN_MEMORY` and `RESOLUTION_RUN` it is null, and the binding is NOT_APPLICABLE.
- **v0 versus v1:**
  - **v0** has no digest. Its binding is UNAVAILABLE_FOR_BYTE_VERIFICATION. Never treat a matching `mappingRunId` as byte verification.
  - **v1 TSV_FILE** with a null or malformed digest is refused.
- **How to verify:**
  1. Run `readVerified`, for the outputs.
  2. Re-hash the **entire TSV file exactly as stored**: comments, header lines, line endings and the final newline all count, and nothing is normalized. Compare the result with `contentSha256`. The helper `MappingContent.verifyFile` does this.
- **Outcomes to keep distinct:**
  - **MATCH:** the file is bound.
  - **MISMATCH:** the file differs from the consumed bytes.
  - **FILE_MISSING:** no artifact is available. This is not a mismatch.
  - **NOT_BOUND:** v0, IN_MEMORY or RESOLUTION_RUN.
- **Three separate fields:**
  - `contentSha256` is a hash of the mapping bytes consumed;
  - `mappingRunId` is an identifier;
  - `policySha256` is the hash of a policy document. It is null for FIXTURE; for RESOLUTION it is the `researcher-resolution-v1` hash.
- **Limits:**
  - The manifest is unsigned and records no TSV location.
  - No shared location or completion contract exists.
  - CR-6 F1: `verifyFile` can throw on a stale `.crc` sidecar.
  - CR-6 F2: take the binding from the same manifest bytes that `readVerified` accepted.
  - CR-6 F4: a G1 `ResolutionMappingSource` must declare `RESOLUTION_RUN`.
