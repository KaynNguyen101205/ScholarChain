# Record 865: documentation-engineer 5A-DOC-805-D (order 862): COMPLETE. Threat-model F-1, final-report I-1 and I-2, and the rev 6 citation

Stored by the orchestrator, which checked the two hashes and the attribution sentence. No sbt was run and nothing was committed.

| File | SHA-256 after | Lines |
|---|---|---|
| `docs/phase-05-threat-model.md` | `da6caa26ffc4b3f0083e61ee9d0ad6a7f3f186cddcb1dcd65a0abfe966f63a78` | 217 |
| `reports/final-report.md` | `106cd4ffef298b82a21cfd6aad4e6142066aa48b841305e06a9beb9d8d32cb01` | 197 |

## Changes

- **Threat model, line 127 (F-1).** A protected value in blob content now blocks unless a line disposition for that path and exact line SHA-256 clears it. A hit in a commit message cannot be cleared, and neither can a hit in a path name. Two lines are cleared because they are already on `origin/main` (records 853 and 861). In the rev 5 result, 1 of 3 raw paths blocks.
- **Threat model, lines 128–134, 140, 153–154, 173–181 and 209–210.** These now cite audit rev 6 (record 861): the two-reading value test, a content scan of every NON_TEXT blob, more assignment forms, and 137/15 controls. They state that the rev 6 re-check (order 863) and the final-HEAD audit result are not yet available.
- **Final report, line 121 (I-1).** "Changes were requested in records 819, 824, 830 and 836". The review word next to the record numbers is gone.
- **Final report, line 123 (I-2).** The 2,759-per-variant run is attributed to record 844 only.

## Checks

- **Links:** 108 relative links, 0 missing.
- **Identifiers and paths:** none in the files. The blocking path and the two cleared-line paths are not named.
- **Final-report invariants:** the attribution sentence is unchanged at line 56, and the 176/24 counts are unchanged.
- **D07:** not touched.

**Next gate:** code-reviewer re-check (order 866).
