# Record 09: code-reviewer report CR-G1-1 (stored by the orchestrator)

**Verdict: APPROVE.** There are no blocking findings: 3 LOW, 1 NIT, 3 INFO. The reviewer is read-only and ran no commands.

**Pin check by the orchestrator, after the review.** `sha256sum -c 07-g1-delta-files.sha256` gave OK for all 10 files, so the reviewed bytes are the pinned bytes.

## Verified against the owner requirements (reviewer's statements)

- **Reader reuse.** The adapter is built only from `ResolutionReader.open` (production) or from a reader result passed to `private[spark] fromReader`. Main code never calls `openWith`, and F-17 bytecode holds. Rows come from `authorships.map(rowOf)`, with no parser and no driver collect (ResolutionMappingSource.scala:74-77, 216-217).
- **Refusals.** A reader refusal becomes MAPPING_SOURCE_REFUSED, with the reader's code first (127-134). On a later Left, the cache is released (140).
- **Provenance.** It is RESOLUTION_RUN, declared explicitly, with `contentSha256 = None`. `policySha256` is the completion's value that the reader's check (b) accepted (182-194). `MappingContent.problem` still requires RESOLUTION_RUN to be kind RESOLUTION with no digest.
- **Rows.** null becomes UNCOVERED, and other statuses are copied (199-205). This matches policy §6.3 (researcher-resolution-v1.md:406-407).
- **Malformed pairs.** The core212 codec rejects them (SourceRecords.scala:647-656), and the reader then refuses with RECORD_DECODE_FAILED. The adapter never repairs a pair, and `CollabGraph.build` refuses with MAPPING_ROW_INVALID (CollabGraph.scala:534-547).
- **Identities.**
  - The J11 runId and composite snapshot go to the reader only.
  - The binding uses the single DBLP_EXTRACT upstream. The codec requires all five roles exactly once (ResolutionRunCompletion.scala:132-137).
  - The binding is compared with the J09 manifest's `run.upstream` (ExportInput.scala:91-92), never with the J11 snapshot.
  - The `CollabGraph.build` binding check is unchanged (237-248).
- **G4 refusal.** It is intact: CollabGraph.scala:257-271 is not in the diff. Tests cover it on the adapter path, the resolver path and the full CLI path (exit 3, nothing written).
- **Policy-hash semantics.** They are kept. Membership in `ResolutionAcceptance.Production`, which holds the one former literal, behaves the same as the old equality check. The change is required: the HEAD literal in MentionMapping.scala breaks ResolutionAcceptanceSpec.scala:389-398. The full hex now appears in main source only in ResolutionAcceptance.scala:45.
- **CLI.** `--snapshot` is now a usage error (exit 2). A missing argument is MAPPING_SOURCE_UNAVAILABLE (exit 3). A bad run ID is INVALID_CONFIG (exit 2). A reader refusal is exit 3. All are tested.
- **Probe.**
  - It makes no `CollabGraph.build` call and holds no config or authorization.
  - It collects small aggregates only.
  - It writes only the `--out` file (which must be new) and `spark-local`.
  - The input tree hashes are unchanged (logs 08 and 13).
- **Phase 5 fixture.** It only gains trailing parameters whose defaults equal the old values. Existing callers are unchanged, and no Phase 5 reader test is weakened.
- **Ownership.** Only `modules/spark/**` changed. There is no change to core, the build, `tests/**` or any shared contract.

## Findings

1. **LOW: cache release on the CLI path** (CollabGraphJob.scala:338-343).
   - A `ResolutionMappingSource` keeps the reader's MEMORY_AND_DISK cache, and nothing calls `release()` after `CollabGraph.build`, whether the build refuses or succeeds.
   - In production `main`, `spark.stop()` frees the cache. In-session callers (the shared test session, `CollabGraphLocalRun`) keep up to the 256 MiB listed-bytes bound.
   - Owner: spark-engineer.
2. **LOW (latent): an empty accepted set breaks every caller** (MentionMapping.scala:75, `ResolutionAcceptance.Production.Accepted.toVector.sorted.head`).
   - An empty accepted set throws `NoSuchElementException` while `MentionMapping` initializes, which surfaces as `ExceptionInInitializerError` for every caller, FIXTURE mappings included.
   - With two values, the message names only one of them; behavior is unaffected.
   - Suggest `headOption` or rendering the whole set. Owner: spark-engineer.
3. **LOW: the probe's output guard accepts other checkouts** (ResolutionMappingCohortProbe.scala `allowedRootOf`).
   - It accepts any tree that contains `modules/spark/target/phase06-int/g1` and `ResolutionReader.scala`. For example, `--out /home/namkhanh/ScholarChain/modules/spark/target/phase06-int/g1/x.txt` would write into the main checkout.
   - The doc claims look-alikes are refused. The actual runs wrote only inside this worktree.
   - Owner: spark-engineer.
4. **NIT: stale test name** (MappingContentSpec.scala:507, "the production resolver still refuses: MAPPING_SOURCE_UNAVAILABLE").
   - The test now passes only because arguments are missing. Owner: spark-engineer.
   - Related items with other owners:
     - Te1MappingContentSpec.scala:812-826 is routed to test-engineer (record 06).
     - The G2 command in record 22, line 47, still uses `--snapshot`. That record belongs to the orchestrator.
5. **INFO: optional extra binding check.** The adapter could also compare the DBLP_EXTRACT `labels` policyVersion (dblp-slice-v2 for B2, dblp-slice-v1 for 4e) with `InputProvenance.upstreamPolicyVersion`. The probe shows they agree for both cohorts. Not required by the order.
6. **INFO: disclosed limits.**
   - The graph manifest records neither the J11 composite snapshot nor a completion digest.
   - The outcome's `resolutionRunCompletionSha256` and the upstream `completionSha256` are not checked. These limits are documented at ResolutionMappingSource.scala:60-66. Pinning the completion needs a manifest revision.
   - D-1 (mapping scope) is open. Without a filter, an authorized real run refuses with MAPPING_ROW_MISMATCH (OpenAlex rows: B2 20161, 4e 19), which fails closed. Leaving the scope unchosen is correct under the order.
7. **INFO: evidence ordering.** The probe file was edited and reformatted after gate 07. It compiled and passed the format check (logs 11 and 12). The orchestrator's final `sbt check` covers it.

## Reviewer contract fields (summary)

| Field | Value |
|---|---|
| STATUS | COMPLETE |
| FILES CREATED / MODIFIED | none |
| COMMANDS RUN | none (Read, Grep and Glob only) |
| Report read before the verdict? | No. The reviewer read record 05 only after reaching the verdict, and found that it agrees with the code. |
| NEXT GATE | TE-G1-1 results, the orchestrator's `sbt check`, then human acceptance |
