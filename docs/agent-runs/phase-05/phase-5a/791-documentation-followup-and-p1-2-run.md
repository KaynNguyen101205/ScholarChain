# Record 791: documentation-engineer 5A-DOC-D07-2 (order 789) COMPLETE; orchestrator L2 run against the r8 jar (review 780 P1-2)

## Documentation follow-up (condensed)

**Files** (owned under record 777, untracked, not committed):

| File | SHA-256 now | Was |
|---|---|---|
| `docs/phase-05-entity-resolution-D07.md` | `d2a35d0cc404f5f8c267be09013613f4860914fcf4320afd42f5cd4013a1d3cc` | `c46fc0e4…` |
| `reports/final-report.md` | `5dfa4bec9f42d34afc0a607163d751bce8086a7e9cdcfe3bba9ec9d6ef1c3f09` | `873ee7c5…` |

The published report and the freeze are unchanged: `git diff --quiet HEAD` exits 0, and the hashes replay.

**Review 780 fixes:**
- **P3-1:** N-1, N-2 and N-5 stand; N-4 is closed; N-3 was addressed empirically.
- **P3-2:** the schema hashes cite record 736 and are replayed in the hash table.
- **P3-3:** the recorded command now uses the absolute `--report-dir`, as record 766 records it.

**"Pending" items replaced by the delivered state:**
- **D07 §12.1, R-B11** (records 781 and 785): layout, entry point, both real exports and counts. F1 to F4 are "follow-up fixes in progress" under order 786, with no result claimed. The S3 copy is storage-engineer's, in Phase 7, under separate authorization.
- **D07 §12.2, r8** (records 775, 782 and 787):
  - the 17-member reader, the revision marker, the core variant API, the ablation wiring, and the label-free `decisionsOnly`;
  - synthetic counts, labeled as synthetic;
  - the `HELD_OUT_RESULT_ALREADY_PUBLISHED` refusal;
  - **no ablation number exists for the 200 pairs**, and a numeric supplement would be post-hoc and not held-out;
  - the frozen evaluator stays reproducible.
- **D07 §12.3, decidedAt:** spec D2 `8f32c6f8…`, with the codec built but not adopted. R-B10 stays partial, and O-1 to O-4 are open.
- **D07 §12.4:** A-1 is closed.
- **Final report §8.9:** a table of the work delivered under order 768.

**Owner gates:**
- every replayed hash equals its record;
- 766 recompute: ALL EQUAL;
- independent suite: 897 comparisons, 0 mismatches;
- links: 0 broken (50 in D07, 35 in the final report);
- the only ID-like tokens are six run IDs;
- no "pending" item remains.

**Owner notes:**
- The order-786 working files changed under the owner during the edit. D07 cites no order-786 result, so a final touch-up is needed if 786 changes counts or manifest bytes.
- `Order771Spec.scala` now hashes to `947e6a33…`, changed under order 783.

## L2 against the r8 jar (P1-2)

- **Command.** `ER_EVAL_JAVA=…/java-17…/bin/java ER_EVAL_CLI_JAR=…/entityResolution-assembly-0.1.0-SNAPSHOT.jar ER_EVAL_FIXTURE_TAG=r8gate python3 -I -B -m unittest discover -s tests/evaluation -t tests/evaluation`
- **The run's own header** names the jar it tested: `ad3881392e3fe920adbce6883d367c09c93a03f95b46872dc3ab9428a7576b13`.
- **Result: Ran 132 tests, OK, exit 0.**
  - L1: violations 0, with 3 allowed policy-document hits and 18 allowed freeze-manifest tool-source hits.
  - The suite includes the black-box CLI tests (78) and the L1 file with the A-1 test.
- **Raw output:** `modules/entity-resolution/target/wo728-freeze/pyeval-r8.out.txt`.
