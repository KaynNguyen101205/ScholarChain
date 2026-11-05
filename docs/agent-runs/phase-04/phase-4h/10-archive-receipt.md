# Phase 4H review archive receipt

This receipt was written after the archive was built, so the archive does not contain it.

| Item | Value |
|---|---|
| **Durable copy** | `/home/namkhanh/scholarchain-review-archives/ScholarChain-phase4h-review-20261105T173610Z-cd53f45c.tar.gz` |
| **SHA-256** | `e2a57a0736410ce36b6592fcc5b42eac8f4ee405ad989ab837ca9aa70e193edc`, printed by the builder and recomputed with `sha256sum` |
| Bytes | 3,724,642 |
| Members | 950: 944 allowlisted repository files, plus 6 generated files (`STATE.txt`, `CHANGED-PATHS.txt`, `tracked-changes-against-base.diff`, `ALLOWLIST.txt`, `HANDOFF-REPORT.md` identical to `09`, `SHA256SUMS`) |
| Builder | `phase-4h/tools/package_4h.py`, derived from `phase-4g/tools/package_4g.py`. Base `cd53f45`, snapshot `gates/h7/h7.post.sha256` |

## Allowlist

| Part | Files |
|---|---|
| H7 snapshot (re-hashed: no drift; includes all 27 delta paths) | 534 |
| Context | 8 |
| Evidence: `phase-4h/` records, tools and gates through `09`, plus `next-slice-4h/` | 402 |

**Excluded:**
- the `target/` run trees, which the evidence holds none of (0 `runs/` paths in the archive);
- `datasets/cache`;
- the 614 local 4G run-tree files;
- credentials, settings, hooks and the test marker.

## Verification after reopening

| Check | Builder | Separate reopen of the durable copy |
|---|---|---|
| Hashes verified | 949 of 949 | 949 of 949 |
| Repository members equal to the live files | 944 of 944 | — |
| Delta present | yes | — |
| Members | — | 950, 0 duplicates, 0 unsafe; member set equal to `SHA256SUMS` |

## Secret-pattern hits

There were 6 hits, all reviewed and kept, so the builder exited 1, as in 4D to 4G:
- **five core configuration test fixtures, unchanged from HEAD:** the AWS documentation example key `AKIAIOSFODNN7EXAMPLE` and a bare private-key header;
- **`phase-4h/tools/package_4h.py` itself,** whose scan pattern contains the literal `github_pat_`.

No credential is present.

**Note:** the archive also holds the three gate logs listed in `09` closure 1. They contain pre-existing-test ORCID strings and are flagged for the human's commit decision.
