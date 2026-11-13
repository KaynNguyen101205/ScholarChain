# Record 000: human work order P8-L2 (verbatim)

Received from the human on 2026-11-13 and archived by the orchestrator. The text between the fences is
the human's message exactly as given.

````text
Run P8-L2 as a local, offline work order. Respond in English.

Confirm the session cwd and Git root are ~/ScholarChain-phase08-embedding,
on phase-08-embedding-local. Start from acceptance records 056–057 and
HEAD eed8da8. If newer local work exists, inspect and preserve it.
Use the existing storage/rag ownership boundaries.

1. PB1 — Metadata-only update. Keep text and embedding configuration fixed.
   Change one metadata field. Verify the new value is readable, the vector
   is reused, the fake embedder receives zero additional calls, and replay
   leaves the same final state.

2. PB2 — Permanent failure within a batch. Mix valid items with one
   permanently failing item. Verify valid items complete, the failure is
   recorded with its item ID and reason, and restart/replay neither repeats
   completed work nor retries the permanent failure indefinitely.

3. Generation switch — Exercise a switch that can already be rejected
   before embedding. Assert zero embedder calls and preservation of the
   active generation. Also test a permitted switch. Keep the L1
   crash-recovery and carried-key regression coverage.

4. Prepare both handoffs while the implementation proceeds:
   - P7 → P8: inspect accepted local 7A commit e0fb89f and
     modules/storage/HANDOFFS.md read-only. Record the exact revision,
     interface symbols or schema, and any unresolved producer decision.
   - P8 → P9: publish a local handoff record for semantic-context v1
     using the accepted L1 format and golden files. Include source revision,
     exact paths, expected bytes or hashes, and one offline verification
     command that the Phase 9 owner can run independently.

Run focused regressions, then the full sbt check and independent review.
Report expected vs actual results, embedder call counts, evidence paths,
and remaining dependencies. Return the package for owner acceptance.

Use synthetic fixtures and fakes only. Keep Bedrock/Voyage placeholders
non-executable. No push, merge, provider calls, AWS execution or spending.
````
