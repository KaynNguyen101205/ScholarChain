# 4G-C: final review APPROVE and hand-off (orchestrator)

**Order:** `20` (H-G0, H-G1 to H-G5). **Final verdict:** code-reviewer **APPROVE**, review 4G-C6-REVIEW-2, after review 1 returned REQUEST_CHANGES (`33`) and the repairs in `34`. The human decides acceptance and commit scope (H-G5).

## Review 2 (delta re-review): APPROVE, 3 INFO

- **Findings 1 to 7 of review 1:**
  - 1, 2, 3 and 7 are resolved;
  - 4, 5 and 6 are correctly dispositioned as record corrections.
- **Delta scope:** the reviewer compared `c4-check-3.post.sha256` with `c6.post.sha256`. Exactly the five ordered files changed, at the ordered hashes.
- **Counts reconcile:**
  - hadoop: 1446 = 1443 + 1 + 2;
  - c4-focused: 596 = 594 + 2;
  - c3-focused: 847 = 846 + 1.
- **The DOI and ROR rules are unchanged.** The `authenticated-orcid` change brings the code back to `16` §2 and is not a weakening.

**INFO findings left open** (none changes behaviour):
1. **Stale wording.** The test title at `CrossrefTextRepairSpec.scala:116` and the header at :12-14 still name `authenticated-orcid` under R-C4-2, while the test body asserts acceptance under R-C6-1. This is an optional wording fix for hadoop-engineer. It is **not repaired**: the order stops after the final review, and the fix would need a new gate cycle. It is left to the human.
2. **The comparator output does not echo its run directories.** The exact C5-3 and C6-2 command lines are now stored as `gates/c5-3/driver-c5-3.sh` (`a4abf6f2…c416`) and `gates/c6-2/driver-c6-2.sh` (`2b2fa308…2c52`). The C5 and C5-2 command lines are recorded in `28` and `30` only.
3. **Layout:** `gates/c5-3` keeps the full run trees (see `34`). The human decides at commit scope.

## Gate results (all observed)

| Gate | Result |
|---|---|
| Frozen design hashes (`16` `b1da49d2…`, `17` `e06c167b…`, `18` `cfdf38c2…`) and sample hashes | verified first (`22`) |
| C0 strict-comparator self-test | n1 to n6 fail at the intended label site with 0 rule-A problems; the 4F comparator passes n1 (the control); the positive case passes (`22`) |
| C1 (`core` and `core212`) | 1486 tests each; APPROVE (`26`) |
| C1-T and C2 independent expectations | recorded before C3 (`23`); unchanged since |
| C3, C3-R1, C3-R2 focused | exit 0: 839, then 846, then 847 |
| T-R1 to T-R8 downstream refusals | all 8 pass |
| C4 | first run exit 1 (one real defect); C4-R1 and C4-R2 exit 0 |
| C5-3 Crossref, all 28 records | **0 differences** against C2 at R=1 and R=2; the rerun is byte-equal |
| C5-3 strict preservation | P3: 258 files, problems=0; demo: 290 files, problems=0; no masking |
| C6-2 `sbt check` | exit 0: contractTests 733, core 1486, core212 1486, hadoop 1446, spark 5 |
| C6-2 dataset suite | 1191 tests OK |
| C6-2 validator | exit 3, byte-identical to `g0-start` (readiness is still BLOCKED) |
| C6-2 hash bracket | identical, `2af3c1ca…4910` |

**Coverage:**
- **Observed:** the 28 Crossref records, through C2 against C5, the 31 OBSERVED adversarial tests, and the core observed-sample spec.
- **Synthetic:** the DEFENSIVE rules, through 90 adversarial tests plus the module and contract vectors.

## Deviations

1. **RunId prefix.** `run-4g…` is not valid hex, so it became `run-49…` before any run.
2. **The first C4 gate failed.** An over-length ORCID or ROR id gave INVALID_TEXT. Ruling R-C4-1 made it SCHEMA_FAILURE. Ruling R-C4-2 overruled C3 interpretation 2 (read-only text is now text-checked). Both were repaired in C3-R1 and C4-R1.
3. **An orchestrator relay error.** I added `authenticated-orcid` to the INVALID_TEXT list in the C3-R1 and C4-R1 messages. Final review 1 caught it, together with the ORCID check order. Rulings R-C6-1 and R-C6-2 fixed both in C3-R2 and C4-R2.
4. **n6 used the `18` §3 injection fallback.** `c0-baseline` has no natural unclassified files. This was confirmed after the fact (`33`).
5. **Record 28's T-R7 excerpt sentence** is corrected in `33`.
6. **The record layout of `gates/c5-3`,** described above.

## Remaining limitations

- The cohort is 28 records and not representative. The DEFENSIVE rules are validated on synthetic lines only.
- **H-G1:** ISSN and ISBN are counted losses.
- **H-G3:** the first non-blank container-title is kept, and series selection is a limitation.
- **H-G2:** `sourceUpdatedAt` is not persisted. The deposited-field tally rule stands.
- Left unasserted (`29`): blank ISSN or ISBN `_NOT_STORED`, the exact sequence-tally units, the `[]` container-title tallies, and the unit of "every one" in a conflict.
- Coverage of `core212` is the shared spec set. Its property-level depth is lower than `core`'s.
- The OQ-C2-4 absence premise for zero counters holds for Crossref only. The OpenAlex reducer emits a zero DUPLICATE counter.
- The `--plan` documentation defect carried from 4G-A.
- The validator's readiness is still BLOCKED (exit 3), as at `g0-start`.
- Review 2 INFO 1: the stale wording.

## STATE

HEAD f529c2beafe9487f9ffb14d689ad8dc97168b265; 0 staged. 4G-A, 4G-B and 4G-C are all unstaged (H-G5).
Final review: APPROVE (4G-C6-REVIEW-2). C6-2: sbt check exit 0; dataset suite 1191 OK; validator exit 3, byte-identical to g0-start.
C6-2 snapshot 2af3c1ca48c7996102b92dceae1f6721b1638e8e99e9345557ff6a8908d14910 (520 paths).
Consumed capture preserved: part-01 0835aa50…, meta 1af57d81…, provenance 0d931f36…, capture script 28b848f1…, transport 6feee7b0….
No acquisition, network, AWS, dataset-cache read, staging, commit, push or cleanup was done.

## END STATE
