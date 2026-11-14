# Human order SP-7: TSV mapping content digest, with the orchestrator's work order

Received 2026-11-13 in the worktree session, after record 34 and the read-only handoffs that followed it.

## State at receipt (observed)

- Branch `phase-06-local-prep`, HEAD `234cc8ccafaa29a6a35791bcc91c0465b687d8df`.
- The source tree is byte-identical to `32-frozen-tree.sha256` (`6f676bc324dae0e997d7a1b7c4d2832667805dff527828e02771b4a9e706e7d3`).
- No JVM is running in the worktree. The marker is 13:58:46 (from full check 4).
- Uncommitted changes:
  - modified: `build.sbt`, `.scalafmt.conf`;
  - untracked: `modules/spark/**/collab/**`, `modules/spark/src/test/resources/{collab/,log4j2.properties}`, `tests/adversarial/spark/**`, `docs/agent-runs/phase-06/**`.

## The order (verbatim)

```
I authorize local implementation and verification of the proposed Phase 6 work order for TSV-backed fixture mapping provenance. Proceed in the existing isolated Phase 6 worktree. Respond in English.

Confirm the branch, HEAD and working-tree state. Preserve the record-32 snapshot, original runs, manifests and evidence. Use spark-engineer for implementation, test-engineer for independent tests within its existing ownership, and code-reviewer for read-only review.

Inspect every mapping construction path. For a TSV-backed fixture, read the file once into a byte snapshot, compute SHA-256 over those exact bytes, and parse that same snapshot. Keep the mapping-content digest distinct from mappingRunId and policySha256. Preserve the documented behavior of in-memory fixtures and resolution mappings.

Use an explicitly named successor draft manifest revision. Require the content digest when publishing a new TSV-backed fixture under that revision. Historical v0 manifests must remain readable under their original semantics. Report a missing historical digest as unavailable for byte verification. Preserve FIXTURE policySha256 and existing graph expectations.

Run focused module and independent tests first. Include two parse-valid TSV inputs with identical mapping semantics but different bytes. Show that they produce different content digests while retaining the same expected graph results. Independently hash the actual input files and compare those hashes with the manifests read back from fresh local run IDs. Also verify refusal to publish a successor TSV-backed manifest without its required digest, and cover the v0, in-memory and resolution paths.

Obtain read-only review and run one final full sbt check on the settled delta. Return the exact changed paths, successor manifest revision and field name, compatibility behavior, run IDs, observed hashes, test results, review outcome and successor snapshot. Include a short handoff for Phase 7 explaining where to find the digest and what a consumer must re-hash to verify the artifact.

Scope is Phase 6 local producer provenance only. Leave locale tests, filter implementation, shared core, storage adapters, serving and real integration outside this change. No staging, commit, merge, rebase, push, cleanup, acquisition, AWS/provider calls or spending. Return the result for my acceptance.
```

## Mapping construction paths (orchestrator inventory)

| Path | File:line | Kind | Bytes |
|---|---|---|---|
| Provenance type | `modules/spark/src/main/.../collab/MentionMapping.scala:22` (`MappingProvenance`, 8 fields) | — | — |
| TSV fixture | test `CollabTestSupport.scala:179` (`FixtureMappingSource.fromTsv`, streams through `BufferedReader`) | FIXTURE | TSV file |
| TSV fixture, CLI | test `CollabGraphLocalRun.scala:52` (`LocalResolver`, `--fixture-mapping`) | FIXTURE | TSV file |
| TSV fixture, specs | `S2EndToEndSpec.scala:31`; TE `Te1CoreFixtureSpec.scala:734` | FIXTURE | TSV file |
| In-memory fixture | `CollabTestSupport.scala:147,388` (the `KnownGraph` mapping; used by run A); TE `Te1Support.scala:157` | FIXTURE | none |
| Hand-built provenance | `ProvenanceRulesSpec.scala:10`; TE `Te1AdversarialInputSpec.scala:12,103,149` (8 positional arguments) | FIXTURE / mixed | none |
| Resolution | main `CollabGraphJob.ProductionResolver` (refuses with `MAPPING_SOURCE_UNAVAILABLE`); test stub `RealInputGateSpec.scala:20` | RESOLUTION | none (G1) |
| Manifest revision | `CollabOutputs.scala:32` `ManifestSchemaVersion = "collab-graph-run-manifest-v0"` | — | — |

## Orchestrator work order SP-7, for spark-engineer (decisions within the human order)

1. **Successor revision.** `collab-graph-run-manifest-v1`. It is still a Spark-local DRAFT (`contractStatus` says so); it is not a shared or core contract.
2. **Fields.** Two new fields under `inputs.mapping`:
   - `contentOrigin`, one of `TSV_FILE`, `IN_MEMORY` or `RESOLUTION_RUN`;
   - `contentSha256`: `sha256:<64 lowercase hex>` over the exact bytes parsed, or null.

   Both are distinct from `mappingRunId` and `policySha256`.
3. **Byte snapshot.** `FixtureMappingSource.fromTsv` reads the file once into a byte array (`Files.readAllBytes`). It hashes that array, and parses the same array (UTF-8). It never re-opens the file.
4. **Source compatibility.** The new `MappingProvenance` fields get defaults (`contentOrigin = IN_MEMORY`, `contentSha256 = None`). Existing positional constructions, including test-engineer's files, keep compiling unchanged.
5. **Publishing rule under v1.**
   - `TSV_FILE` requires a well-formed `contentSha256`. Otherwise the run refuses before writing any output: a new refusal code, ordinary exit-3 refusal semantics.
   - `IN_MEMORY` and `RESOLUTION_RUN` publish with a null content digest.
   - `RESOLUTION_RUN` byte binding (the resolution run's completion digest) is G1, outside this order.
   - The FIXTURE `policySha256` stays null, and the existing label and policy rules are unchanged.
6. **Reading.**
   - `readVerified` keeps accepting v0 manifests under their original semantics.
   - A small inspection API reports the mapping-content binding of a manifest as one of:
     - `BOUND(sha)` for v1 with a digest;
     - `NOT_APPLICABLE(origin)` for v1 `IN_MEMORY` or `RESOLUTION_RUN`;
     - `UNAVAILABLE_FOR_BYTE_VERIFICATION` for v0, or for v1 without a digest, which must not happen.
   - A consumer helper re-hashes a candidate mapping file and compares it with the bound digest.
   - `--verify-run` prints the binding.
7. **Tests (module).**
   - The byte-snapshot parse.
   - Two parse-valid TSVs with identical mapping semantics and different bytes: different digests, identical graph tables.
   - The v1 refusal without a digest.
   - A v0 manifest read and reported as unavailable.
   - In-memory and resolution origins.
   - FIXTURE `policySha256` stays null.
   - All existing record 02/08/13 expectations unchanged.
8. **Resources.** Add one byte-variant TSV resource with the same mapping rows as `s2-fixture-mapping.tsv` and different bytes, for example a changed comment line. It goes in `modules/spark/src/test/resources/collab/`.
9. **Fresh local runs** (new IDs; earlier runs 60680–60691 untouched):
   - `run-…60692`: A, in-memory;
   - `run-…60693`: B with the original TSV;
   - `run-…60694`: B with the byte-variant TSV;
   - `--verify-run` on each.
10. **Do not change:** locale tests (N-h), filters, shared core, storage, serving, test-engineer files, `build.sbt`.
