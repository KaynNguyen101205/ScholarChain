# Record 029: human order, P8-L2 CM-7 and different-run recovery (verbatim)

Received 2026-11-13 after the read-only consultation (archived as record 030). Supplies no acceptance and no
commit authorization.

````text
Continue P8-L2 in the existing isolated worktree. Respond entirely in English.

The consultation is complete as a read-only assessment, not approval of D-1–D-6. Keep acceptance and commit pending. No contract changes, merge, rebase, push, cleanup, AWS, provider calls or spending.

1. Through test-engineer, add independent CM-7:

* Follow CM-2, with A producer Ra and B producer Rb.
* Keep provenance versions equal and producer run IDs different.
* Update B’s sourcePointer to p1.
* Switch back to A with the chunk carried.
* Assert selection succeeds, zero embedding calls, metadataUpdated = 1, sourcePointer = p1, complete provenance from B, and metadata runId equal to the reconciling run.
* Assert target identity/model fields and vector bytes remain correct.

Do not implement behavior merely to match a guessed expectation. If the test contradicts the documented rule, report and route the finding to storage-engineer.

2. Add a bounded independent observation of interruption followed by a DIFFERENT run:

* Interrupt after the reconciled metadata is committed but before selection.
* Resume through a different run ID.
* Assert exact served metadata, provenance, selection pointer and committedByRunId.
* Distinguish record-writing attribution from selection attribution.
    Do not invent a requirement that every served record must claim the promoting run. Report whether the observed behavior satisfies the existing documented local contract.

3. Preserve the local CM-6c exception explicitly. Do not redesign run vocabulary or the serving set before D-2/D-4 decisions.
4. Run focused independent tests first. Route actual violations of the existing local contract to their owner. Obtain read-only review. After the final test/code snapshot is settled, run the required final sbt check once; do not run competing full builds.
5. Produce a successor acceptance package with exact paths and hashes. Preserve prior records. Report CM-7 and different-run recovery separately, including what was observed and which attribution decisions remain deferred.

Keep the malformed metadataRecord fallback explicitly documented as an unresolved integrity limitation; do not claim that all query-time integrity checks are implemented.

For HQ, summarize:

* No implemented graph/index serving release.
* Current Phase 8 serving membership can span writer runs.
* Therefore one serving-loadRunId pre-top-K filter requires an approved membership/publication design.
* Request behavior during promotion needs an owner decision; historical concurrent serving is not automatically required.
* D-6 adapter consolidation remains a proposal pending approved contracts.
* Real-service behavior remains unverified.

No human acceptance or commit authorization is supplied.
````
