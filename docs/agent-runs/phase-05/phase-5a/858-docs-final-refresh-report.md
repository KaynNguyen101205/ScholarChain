# Record 858: documentation-engineer 5A-DOC-805-C (order 855): COMPLETE. Final refresh of D07, the final report and the threat model

Stored by the orchestrator, which checked the three hashes, the published report and the attribution sentence itself. No sbt was run and nothing was committed.

| File | SHA-256 after |
|---|---|
| `docs/phase-05-entity-resolution-D07.md` | `4eef6329c8003eb43af8ce7c416bb6438f0b3cf3a900869698c2bdaf18fdcc67` |
| `reports/final-report.md` | `a34b6f4eeb2d95b01b6a049455c993ec1e727c2adf123401192ab6a41cb9cc9f` |
| `docs/phase-05-threat-model.md` | `8918a2d43dbf47f045dbb7a2a908a6f305246e085d51819497db466ef231a6cc` |

## What changed, by review 852 Part B finding

| Item | Change |
|---|---|
| B-1 | The "pending" and "no final check" statements now cite the consult (record 846, CONSULT-APPROVE), code review 850 Part A, and the final check (record 854, with per-project counts). Record 843 is kept as the earlier check that did not cover the order-838 code. |
| B-2 | The threat tests now cite checks 843 and 854 and code review 850 Part B. The B-L1 note is included. |
| B-3 | The threat model states that, from rev 5, protected values also block in path names, are never clearable, and are listed only in withheld form. |
| B-4 | The threat model states that dispositions are keyed by path and line SHA-256 and clear only the categories they name. |
| B-5 | Record 808 is added to the records that stated 716. The repository-URL row in D07 §1.1 now gives 0 for dblp-real and export-100. |
| B-I1 | R2 is described as a pairwise MENTION ACCEPT despite a work-level conflict, not a resolution-run merge. This applies in D07, the threat model and the final report. |
| Audit | The threat model's audit statements now cite record 853 (rev 5) by category only, with one blocking path and no path named. No verdict on rev 5 is cited (order 856 is running). |
| D07:44, :52 | Reworded to "**Not accepted.** Code review: records …", avoiding review words with record numbers. |

## Checks

- **Links:** 197 relative links, 0 missing.
- **Attribution sentence:** appears once in each file, unchanged.
- **Counts:** lines carrying the 176 and 24 counts are unchanged.
- **Content:** no identifier, and the blocking path is not named.
- **Published report:** `docs/phase-05-evaluation-2ccedbb5/` is unchanged; the orchestrator re-ran `git diff --quiet`.

## Owner's flags

- `reports/final-report.md:121` was left unchanged. It combines "reviews" with record numbers, so the audit rerun on the final HEAD may flag it.
- Every changed line has a new line SHA-256, so earlier dispositions on those lines no longer apply. The audit is rerun on the final HEAD.
- The guard blocked one replacement script because its text named a credential file. The owner did not bypass the guard and reworded the passage instead.
