# Record 017: work order P8-T6 (test-engineer), independent carried-metadata tests

Issued by the orchestrator, 2026-11-13. Owner: `test-engineer`. Phase 8, order P8-L2 continuation
(record 015). Tests compile on the `rag` Test classpath (Scala 3). No Scala 2.12 boundary.

## Required

1. Read record 015 (the human's order) and record 016 (inspection, field classes, proposed rule and
   frozen expectations). Then write a new suite, for example `CarriedMetadataSpec`, under
   `tests/adversarial/embedding/**`, covering rows CM-1, CM-2 (with its replay and its switch back to
   B), CM-3, CM-4, CM-5 and D1.
   - Assert the exact readable metadata through `LocalVectorQuery.query` -> `QueryHit.metadata`.
   - For each field class of record 016 section 2, assert what the row requires:
     - source-document fields equal the authoritative values;
     - model-specific fields equal the target fingerprint's;
     - the vector key and the vector file bytes are unchanged;
     - run/audit fields are only reported, not compared, except where row CM-2 freezes the metadata
       `runId`.
   - Also assert provider call counts, outcome codes, selection and byte identity outside per-run
     files.
2. Use existing public symbols only, as in P8-T5. Read counts through `report.toJson`. Do not assert
   event names other than `carried-metadata-reconciled`.
3. Write the "before" assertions as the **after-repair** expectations. The before run then
   establishes the finding: the rows that fail show where obsolete metadata is restored.
   - Additionally, record the observed served values of CM-2, CM-3 and CM-4 before the repair in the
     test output, for example with `info(...)`, so the finding is evidence and not inference.
4. Update your `Pb5CarriedIdentitySpec` "PB1 control (not PB5)" to the rule of record 016 section 3:
   the carried chunk is reconciled to the selected metadata. List the change before and after. Do
   not weaken any other claim.
5. Before run, one sbt process, JDK 17:
   `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "rag/testOnly scholarchain.adversarial.embedding.*"`
   Save the output to `target/p8l2-gates/T6-before/adversarial.log`. Report exact counts, every
   failing test with its first failure line, and the observed pre-repair served values.

## Limits

- Write only `tests/adversarial/embedding/**` and `target/p8l2-gates/T6-before/**`.
- No production code, no `modules/**`, no `docs/**`.
- Synthetic fakes only. No network, provider or AWS.
- No `sbt check`, no concurrent sbt, no `git stash`, commit or reset. Do not invoke other agents.

## Report

Use the report contract of `docs/agents.md`. Add:
- the test list mapped to rows;
- the before counts;
- the pre-repair finding, with the observed values;
- the changed existing assertions;
- the SHA-256 of every file you created or modified.
