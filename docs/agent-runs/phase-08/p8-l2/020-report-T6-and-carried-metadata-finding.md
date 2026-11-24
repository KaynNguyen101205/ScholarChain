# Record 020: P8-T6 report (test-engineer) and the carried-metadata finding

Report received 2026-11-13 (STATUS: COMPLETE). Condensed by the orchestrator; marked items **verified**.

## Files

| File | SHA-256 |
|---|---|
| created `tests/adversarial/embedding/.../CarriedMetadataSpec.scala` (16 tests) | `8f7979b1ca7bacbf3534dac7ff09b522a7c690cbf608d87077a238a9f2afdd8c` (verified) |
| modified `.../Pb5CarriedIdentitySpec.scala` ("PB1 control" test and its header only) | before `df871255...af90f` (= HEAD), after `76609db74c5f089cdfcb93040a879df857d267a3686cb48b2438ba73dc9f17b9` (verified) |
| `gates/T6-before/adversarial.log` | `ab3c3829c409becfc730ec99be5e7344bd50652849eef30b5e77d3f6d10fcbbc` (verified) |
| `gates/T6-before/adversarial.attempt1-test-defect.log` (first attempt, test bug, kept) | `1496d213c67bd669db8542915f3ba7a08b399efc7c64161cfd9c1a3a32e7ad88` |

Production code unchanged during P8-T6: `014a-final-snapshot.SHA256SUMS` verifies (verified).

## Before run (`rag/testOnly scholarchain.adversarial.embedding.*`)

**Verified:** 217 run, 208 succeeded, 9 failed (exit 1). The 201 earlier tests all pass; 9 of the 16 new
or changed tests fail: Pb5 "PB1 control"; CM-2 step 4 (3 tests); CM-3; CM-3 extension; CM-4; CM-5;
CM-5 with CM-4. Passing before: field-class partition, fixture precondition, CM-1, CM-2 steps 1-3,
CM-2 provenance (trivially: p0 and p1 share provenance), CM-2 replay, CM-2 back to B, D1.

Deviation: two sbt runs instead of one; the first exposed a test bug (selection read after step 5);
both runs had 217/208/9 with the same failing tests.

## Finding (from `info` lines in the before log; verified for CM-2)

**An older target generation silently restores obsolete source-document metadata on a switch with a
carried chunk.**

- CM-2 step 4 (metadata updated to p1 while B was selected, then switch to A with R2 carried):
  SELECTED A, exit 0, calls 0, metadataUpdated 0; R2 served under the same key
  `chk1:e8551c9c...` with **`sourcePointer` p0**, metadata `runId` = run 1, fpA model fields.
- CM-3 (B built fresh with different source metadata): served p0; the CM-3 extension shows every
  source-document field (researcherIds, communityIds, years, provenance producer/sources/sourcesPointer)
  is A's obsolete value.
- CM-4 (B's authoritative record forged): no rejection; the switch selects A serving p0.
- CM-1 (the human's literal sequence: update while A selected, then B, then back to A): **no rollback**;
  R2 served p1 from A's own step-2 record.
- CM-5: the other index's outcome, files and calls are unaffected.
- D1 (disposition 1): passes before any change: R1 v2's vector persisted, commit blocked, v1 served,
  next run reuses (calls 0) and serves v2.

Model-specific fields (`modelId`, `modelVersion`, `fingerprintId`) were always the target's; the defect
is confined to the source-document class.

## Changed existing assertion

`Pb5CarriedIdentitySpec` "PB1 control (not PB5)": from "accepted with fa's stored, stale metadata" to
"reconciled to fb's selected sourcePointer with fa's key, vector file and model fields". The raw vector
file assertion (fa's file keeps run-1 pointer, never rewritten) is kept; added query assertions:
chunk, effective `sourcePointer` = fb's, `documentType`, `modelId` = fa's, `fingerprintId` = fa's.

## Test-owner notes

Assertions beyond the frozen rows (created/modified file sets at CM-2 and CM-4, no event on no-op
steps, D1 reusedVectors 1) and rule-level tests (CM-3 extension, CM-5 with CM-4). CM-4 tests one
unreconcilable kind (forged record bytes) only.
